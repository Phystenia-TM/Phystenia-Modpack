package ru.nikkey.explosionopt;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.Comparator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Benchmark helpers, registered only with -Dexplosionopt.debug=true (never on a normal server).
 * /eodebug ticket <cx> <cz> <radius> moves a non-blocking chunk ticket like a moving player;
 * /eodebug spikes reports tick time stats since the last call.
 */
public final class DebugCommands {
    private DebugCommands() {}

    private static final TicketType<ChunkPos> TICKET = TicketType.create("explosionopt_debug", Comparator.comparingLong(ChunkPos::toLong));
    private static ChunkPos ticketPos;
    private static int ticketRadius;

    private static volatile long tickStart;
    private static volatile boolean inTick;
    private static Thread serverThread;
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> SPIKE_FRAMES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger SPIKE_SAMPLES = new java.util.concurrent.atomic.AtomicInteger();
    private static long maxNs, totalNs;
    private static int ticks, over50, over100, gapsOver100;
    private static long maxGapNs;

    static void registerIfEnabled() {
        if (!Boolean.getBoolean("explosionopt.debug")) return;
        ExplosionOpt.LOGGER.warn("Explosion Optimizer debug commands are enabled (/eodebug)");
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, e -> e.getDispatcher().register(
                Commands.literal("eodebug").requires(s -> s.hasPermission(4))
                        .then(Commands.literal("ticket")
                                .then(Commands.argument("cx", IntegerArgumentType.integer())
                                        .then(Commands.argument("cz", IntegerArgumentType.integer())
                                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 32))
                                                        .executes(c -> moveTicket(c.getSource(),
                                                                IntegerArgumentType.getInteger(c, "cx"),
                                                                IntegerArgumentType.getInteger(c, "cz"),
                                                                IntegerArgumentType.getInteger(c, "radius"))))))
                                .then(Commands.literal("clear").executes(c -> clearTicket(c.getSource()))))
                        .then(Commands.literal("spikes").executes(c -> spikes(c.getSource())))
                        .then(Commands.literal("spikeprof").executes(c -> spikeProfile(c.getSource())))
                        .then(Commands.literal("packetcost").executes(c -> packetCost(c.getSource())))
                        .then(Commands.literal("serbench").executes(c -> serializeBench(c.getSource())))));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, e -> {
            serverThread = Thread.currentThread();
            long now = System.nanoTime();
            if (tickStart != 0) {
                long gap = now - tickStart;
                maxGapNs = Math.max(maxGapNs, gap);
                if (gap > 100_000_000L) gapsOver100++;
            }
            tickStart = now;
            inTick = true;
        });
        Thread sampler = new Thread(DebugCommands::sampleLoop, "ExplosionOpt-SpikeSampler");
        sampler.setDaemon(true);
        sampler.start();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
            inTick = false;
            long d = System.nanoTime() - tickStart;
            ticks++;
            totalNs += d;
            maxNs = Math.max(maxNs, d);
            if (d > 50_000_000L) over50++;
            if (d > 100_000_000L) over100++;
        });
    }

    /** While more than 60 ms passed since the last tick start (long tick or late next tick), sample the server thread stack every 2 ms. */
    private static void sampleLoop() {
        while (true) {
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                return;
            }
            Thread t = serverThread;
            if (t == null || System.nanoTime() - tickStart < 60_000_000L) continue; // long tick or late next tick
            StackTraceElement[] st = t.getStackTrace();
            SPIKE_SAMPLES.incrementAndGet();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (StackTraceElement f : st) {
                String c = f.getClassName();
                String key = c.substring(c.lastIndexOf('.') + 1) + "." + f.getMethodName();
                if (seen.add(key)) SPIKE_FRAMES.merge(key, 1, Integer::sum);
            }
        }
    }

    private static int spikeProfile(CommandSourceStack src) {
        int n = Math.max(1, SPIKE_SAMPLES.getAndSet(0));
        StringBuilder sb = new StringBuilder("spike samples=" + n + System.lineSeparator());
        SPIKE_FRAMES.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(70)
                .forEach(en -> sb.append(String.format(java.util.Locale.ROOT, "%5.1f%% %s%n", 100.0 * en.getValue() / n, en.getKey())));
        SPIKE_FRAMES.clear();
        String out = sb.toString();
        src.sendSuccess(() -> Component.literal(out), false);
        return 1;
    }

    /** Time to build the chunk packet a player would receive, for loaded chunks around the debug ticket. */
    private static int packetCost(CommandSourceStack src) {
        if (ticketPos == null) return 0;
        ServerLevel level = src.getServer().overworld();
        long total = 0, max = 0;
        int n = 0;
        for (int x = -ticketRadius; x <= ticketRadius; x++) {
            for (int z = -ticketRadius; z <= ticketRadius; z++) {
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(ticketPos.x + x, ticketPos.z + z);
                if (chunk == null) continue;
                long t = System.nanoTime();
                new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
                long d = System.nanoTime() - t;
                total += d;
                max = Math.max(max, d);
                n++;
            }
        }
        String msg = String.format(java.util.Locale.ROOT, "chunk packets: n=%d avg=%.3fms max=%.3fms -> 64 chunks/tick = %.1fms",
                n, n == 0 ? 0.0 : total / 1e6 / n, max / 1e6, n == 0 ? 0.0 : 64 * total / 1e6 / n);
        src.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    /** Serialize the loaded chunks around the debug ticket 3 times (what an unload save does) and time it. */
    private static int serializeBench(CommandSourceStack src) {
        if (ticketPos == null) return 0;
        ServerLevel level = src.getServer().overworld();
        java.util.List<net.minecraft.world.level.chunk.LevelChunk> chunks = new java.util.ArrayList<>();
        for (int x = -ticketRadius; x <= ticketRadius; x++) {
            for (int z = -ticketRadius; z <= ticketRadius; z++) {
                net.minecraft.world.level.chunk.LevelChunk c = level.getChunkSource().getChunkNow(ticketPos.x + x, ticketPos.z + z);
                if (c != null) chunks.add(c);
            }
        }
        if (chunks.isEmpty()) return 0;
        for (var c : chunks) net.minecraft.world.level.chunk.storage.ChunkSerializer.write(level, c); // warm up
        long t = System.nanoTime();
        for (int rep = 0; rep < 3; rep++) {
            for (var c : chunks) net.minecraft.world.level.chunk.storage.ChunkSerializer.write(level, c);
        }
        double perChunk = (System.nanoTime() - t) / 1e6 / (3.0 * chunks.size());
        String msg = String.format(java.util.Locale.ROOT, "serialize: chunks=%d avg=%.3fms/chunk (biomeCodecCache=%s)",
                chunks.size(), perChunk, Config.CHUNK_BIOME_CODEC_CACHE.get());
        src.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int moveTicket(CommandSourceStack src, int cx, int cz, int radius) {
        ServerLevel level = src.getServer().overworld();
        ChunkPos pos = new ChunkPos(cx, cz);
        level.getChunkSource().addRegionTicket(TICKET, pos, radius, pos);
        if (ticketPos != null) level.getChunkSource().removeRegionTicket(TICKET, ticketPos, ticketRadius, ticketPos);
        ticketPos = pos;
        ticketRadius = radius;
        return 1;
    }

    private static int clearTicket(CommandSourceStack src) {
        if (ticketPos != null) {
            src.getServer().overworld().getChunkSource().removeRegionTicket(TICKET, ticketPos, ticketRadius, ticketPos);
            ticketPos = null;
        }
        return 1;
    }

    // ---------------------------------------------------------------- GC time between reports

    private static long gcCount0 = gcCount(), gcTime0 = gcTime();

    private static long gcCount() {
        long n = 0;
        for (var gc : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, gc.getCollectionCount());
        return n;
    }

    private static long gcTime() {
        long n = 0;
        for (var gc : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, gc.getCollectionTime());
        return n;
    }

    private static int spikes(CommandSourceStack src) {
        long gcN = gcCount(), gcT = gcTime();
        String msg = String.format(java.util.Locale.ROOT,
                "ticks=%d avg=%.1fms max=%.1fms over50=%d over100=%d | tick interval max=%.1fms over100=%d | gc=%d %dms",
                ticks, ticks == 0 ? 0.0 : totalNs / 1e6 / ticks, maxNs / 1e6, over50, over100, maxGapNs / 1e6, gapsOver100,
                gcN - gcCount0, gcT - gcTime0);
        gcCount0 = gcN;
        gcTime0 = gcT;
        ticks = over50 = over100 = gapsOver100 = 0;
        maxNs = totalNs = maxGapNs = 0;
        src.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }
}
