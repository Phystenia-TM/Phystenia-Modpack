package ru.nikkey.explosionopt;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import ru.nikkey.explosionopt.mixin.ExplosionAccessor;
import ru.nikkey.explosionopt.mixin.PrimedTntAccessor;

/**
 * Collects TNT explosions during a level tick and resolves them at its end:
 * block rays are computed in parallel on a read-only snapshot, then every explosion is
 * applied on the server thread through the normal Level#explode path (events, entities, drops, packets).
 */
public final class ExplosionBatcher {
    private ExplosionBatcher() {}

    public record Pending(PrimedTnt source, double x, double y, double z, float radius, boolean usedPortal) {}

    private static final Map<ServerLevel, List<Pending>> QUEUES = new IdentityHashMap<>();
    private static ForkJoinPool pool;
    private static int poolSize;
    private static boolean warnedFailure;

    public static void enqueue(ServerLevel level, Pending pending) {
        QUEUES.computeIfAbsent(level, l -> new ArrayList<>()).add(pending);
    }

    static void clearAll() {
        QUEUES.clear();
    }

    static void flush(ServerLevel level) {
        List<Pending> queue = QUEUES.remove(level);
        if (queue == null || queue.isEmpty()) return;
        long budgetNs = Config.BATCH_TICK_BUDGET_MS.get() * 1_000_000L;
        int slice = Config.BATCH_SLICE_SIZE.get();
        long start = System.nanoTime();
        int pos = 0;
        while (pos < queue.size()) {
            int end = Math.min(pos + slice, queue.size());
            processSlice(level, queue.subList(pos, end));
            pos = end;
            if (budgetNs > 0 && System.nanoTime() - start >= budgetNs) break;
        }
        if (pos < queue.size()) {
            // carry the rest over to the next tick, ahead of explosions queued later
            List<Pending> rest = new ArrayList<>(queue.subList(pos, queue.size()));
            List<Pending> newer = QUEUES.remove(level);
            if (newer != null) rest.addAll(newer);
            QUEUES.put(level, rest);
        }
    }

    /** Number of explosions still waiting in this level (for diagnostics). */
    public static int queued(ServerLevel level) {
        List<Pending> q = QUEUES.get(level);
        return q == null ? 0 : q.size();
    }

    private static void processSlice(ServerLevel level, List<Pending> list) {
        int n = list.size();

        // ---- phase 1 (server thread): probes, random numbers, chunk snapshot
        Explosion[] probes = new Explosion[n];
        ExplosionDamageCalculator[] calcs = new ExplosionDamageCalculator[n];
        float[][] randoms = new float[n][];
        Long2ObjectOpenHashMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        for (int i = 0; i < n; i++) {
            Pending p = list.get(i);
            probes[i] = new Explosion(level, p.source(), Explosion.getDefaultDamageSource(level, p.source()), calculator(p),
                    p.x(), p.y(), p.z(), p.radius(), false, Explosion.BlockInteraction.DESTROY,
                    ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER, SoundEvents.GENERIC_EXPLODE);
            calcs[i] = ((ExplosionAccessor) probes[i]).explosionopt$getDamageCalculator();
            float[] rnd = new float[RayCaster.RAY_COUNT];
            for (int r = 0; r < rnd.length; r++) rnd[r] = level.random.nextFloat();
            randoms[i] = rnd;

            double reach = RayCaster.maxReach(p.radius());
            int minCx = Mth.floor(p.x() - reach) >> 4, maxCx = Mth.floor(p.x() + reach) >> 4;
            int minCz = Mth.floor(p.z() - reach) >> 4, maxCz = Mth.floor(p.z() + reach) >> 4;
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    long key = ChunkPos.asLong(cx, cz);
                    if (!chunks.containsKey(key)) {
                        chunks.put(key, level.getChunkSource().getChunkNow(cx, cz));
                    }
                }
            }
        }

        // ---- phase 2 (workers): block rays
        @SuppressWarnings("unchecked")
        List<BlockPos>[] results = new List[n];
        int minY = level.getMinBuildHeight();
        int height = level.getHeight();
        List<Callable<Void>> tasks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            final int idx = i;
            tasks.add(() -> {
                Pending p = list.get(idx);
                try {
                    SnapshotView view = new SnapshotView(chunks, minY, height);
                    results[idx] = RayCaster.cast(view, probes[idx], calcs[idx], p.x(), p.y(), p.z(), p.radius(), randoms[idx]);
                } catch (Throwable t) {
                    results[idx] = null; // fall back to vanilla rays on the server thread
                    reportFailure(t);
                }
                return null;
            });
        }
        if (n >= Config.BATCH_PARALLEL_THRESHOLD.get() && threads() > 1) {
            try {
                for (Future<Void> f : pool().invokeAll(tasks)) {
                    f.get();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                reportFailure(e.getCause());
            }
        } else {
            for (Callable<Void> t : tasks) {
                try {
                    t.call();
                } catch (Exception e) {
                    reportFailure(e);
                }
            }
        }

        // ---- phase 3 (server thread): apply explosions in order through the vanilla path
        for (int i = 0; i < n; i++) {
            Pending p = list.get(i);
            if (results[i] != null) {
                ExplosionContext.offer(p.source(), results[i]);
            }
            try {
                level.explode(p.source(), Explosion.getDefaultDamageSource(level, p.source()), calculator(p),
                        p.x(), p.y(), p.z(), p.radius(), false, Level.ExplosionInteraction.TNT);
            } finally {
                ExplosionContext.clearOffer();
            }
        }
    }

    /** Same calculator choice as PrimedTnt#explode; null lets Explosion create the entity-based one. */
    private static ExplosionDamageCalculator calculator(Pending p) {
        return p.usedPortal() ? PrimedTntAccessor.explosionopt$getUsedPortalCalculator() : null;
    }

    private static void reportFailure(Throwable t) {
        if (!warnedFailure) {
            warnedFailure = true;
            ExplosionOpt.LOGGER.warn("Parallel explosion ray computation failed, falling back to vanilla for affected explosions "
                    + "(further failures are not logged)", t);
        }
    }

    private static int threads() {
        int cfg = Config.BATCH_THREADS.get();
        return cfg > 0 ? cfg : Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
    }

    private static ForkJoinPool pool() {
        int size = threads();
        if (pool == null || poolSize != size) {
            if (pool != null) pool.shutdown();
            ClassLoader cl = Thread.currentThread().getContextClassLoader();
            AtomicInteger counter = new AtomicInteger();
            pool = new ForkJoinPool(size, p -> {
                var t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
                t.setName("ExplosionOpt-Worker-" + counter.incrementAndGet());
                t.setDaemon(true);
                t.setContextClassLoader(cl);
                return t;
            }, null, false);
            poolSize = size;
        }
        return pool;
    }
}
