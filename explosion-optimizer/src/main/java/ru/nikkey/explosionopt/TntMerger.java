package ru.nikkey.explosionopt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;

/**
 * Merges primed TNT once per merge tick with a spatial grid (O(N)) instead of every TNT
 * querying the entity sections around itself. The grid is shifted by half a cell on every
 * other pass so groups split by a cell border still merge on the next pass.
 */
public final class TntMerger {
    private TntMerger() {}

    private record Cell(long x, long y, long z) {}

    private static final Map<ServerLevel, List<PrimedTnt>> TICKED = new IdentityHashMap<>();

    /** Whether TNT ticking this tick should register for merging. */
    public static boolean isMergeTick(ServerLevel level) {
        return Config.MERGE_ENABLED.get() && level.getGameTime() % Config.MERGE_INTERVAL.get() == 0;
    }

    public static void register(ServerLevel level, PrimedTnt tnt) {
        TICKED.computeIfAbsent(level, l -> new ArrayList<>()).add(tnt);
    }

    static void mergeAll(ServerLevel level) {
        List<PrimedTnt> list = TICKED.remove(level);
        if (list == null || list.size() < 2) return;

        double cell = Config.MERGE_RADIUS.get();
        int tolerance = Config.MERGE_FUSE_TOLERANCE.get();
        int max = Config.MERGE_MAX_COUNT.get();
        double shift = (level.getGameTime() / Config.MERGE_INTERVAL.get()) % 2 == 0 ? 0.0 : cell * 0.5;

        HashMap<Cell, List<PrimedTnt>> cells = new HashMap<>(list.size());
        for (PrimedTnt tnt : list) {
            if (tnt.isRemoved()) continue;
            Cell key = new Cell(
                    (long) Math.floor((tnt.getX() + shift) / cell),
                    (long) Math.floor((tnt.getY() + shift) / cell),
                    (long) Math.floor((tnt.getZ() + shift) / cell));
            List<PrimedTnt> leaders = cells.computeIfAbsent(key, k -> new ArrayList<>(2));
            MergeableTnt t = (MergeableTnt) tnt;
            boolean merged = false;
            for (PrimedTnt leader : leaders) {
                MergeableTnt l = (MergeableTnt) leader;
                if (!leader.isRemoved()
                        && Math.abs(leader.getFuse() - tnt.getFuse()) <= tolerance
                        && l.explosionopt$getCount() + t.explosionopt$getCount() <= max) {
                    l.explosionopt$absorb(tnt);
                    merged = true;
                    break;
                }
            }
            if (!merged) leaders.add(tnt);
        }
    }

    // ---------------------------------------------------------------- merge on spawn

    private static ServerLevel spawnLevel;
    private static long spawnTick = Long.MIN_VALUE;
    private static final HashMap<Cell, List<PrimedTnt>> SPAWNED = new HashMap<>();

    /**
     * Called before a TNT block primed by an explosion is added to the level. Returns true if it was
     * merged into a TNT spawned nearby during this tick (then it must not be added).
     */
    public static boolean mergeOnSpawn(ServerLevel level, PrimedTnt tnt) {
        if (!Config.MERGE_ENABLED.get() || (Object) tnt.getClass() != PrimedTnt.class) return false;
        long tick = level.getGameTime();
        if (level != spawnLevel || tick != spawnTick) {
            SPAWNED.clear();
            spawnLevel = level;
            spawnTick = tick;
        }
        double cell = Config.MERGE_RADIUS.get();
        int tolerance = Config.MERGE_FUSE_TOLERANCE.get();
        int max = Config.MERGE_MAX_COUNT.get();
        Cell key = new Cell((long) Math.floor(tnt.getX() / cell), (long) Math.floor(tnt.getY() / cell), (long) Math.floor(tnt.getZ() / cell));
        List<PrimedTnt> leaders = SPAWNED.computeIfAbsent(key, k -> new ArrayList<>(2));
        for (PrimedTnt leader : leaders) {
            MergeableTnt l = (MergeableTnt) leader;
            if (!leader.isRemoved()
                    && Math.abs(leader.getFuse() - tnt.getFuse()) <= tolerance
                    && l.explosionopt$getCount() + ((MergeableTnt) tnt).explosionopt$getCount() <= max) {
                l.explosionopt$absorb(tnt);
                return true;
            }
        }
        leaders.add(tnt);
        return false;
    }

    static void clearAll() {
        TICKED.clear();
        SPAWNED.clear();
        spawnLevel = null;
    }
}
