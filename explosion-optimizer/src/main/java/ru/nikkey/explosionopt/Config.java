package ru.nikkey.explosionopt;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public enum MergeMode { SCALE, REPEAT }
    public enum ExposureMode { FULL, SINGLE_RAY, NONE }
    public enum DropMode { VANILLA, MERGE, NONE }

    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    // --- TNT merging
    public static final ModConfigSpec.BooleanValue MERGE_ENABLED;
    public static final ModConfigSpec.DoubleValue MERGE_RADIUS;
    public static final ModConfigSpec.IntValue MERGE_FUSE_TOLERANCE;
    public static final ModConfigSpec.IntValue MERGE_MAX_COUNT;
    public static final ModConfigSpec.IntValue MERGE_INTERVAL;
    public static final ModConfigSpec.EnumValue<MergeMode> MERGE_MODE;
    public static final ModConfigSpec.DoubleValue MERGE_MAX_RADIUS;
    public static final ModConfigSpec.IntValue MERGE_MAX_REPEAT;

    // --- Batching / parallel rays
    public static final ModConfigSpec.BooleanValue BATCH_ENABLED;
    public static final ModConfigSpec.IntValue BATCH_THREADS;
    public static final ModConfigSpec.IntValue BATCH_PARALLEL_THRESHOLD;
    public static final ModConfigSpec.IntValue BATCH_TICK_BUDGET_MS;
    public static final ModConfigSpec.IntValue BATCH_SLICE_SIZE;

    // --- Entity exposure
    public static final ModConfigSpec.EnumValue<ExposureMode> EXPOSURE_TNT;
    public static final ModConfigSpec.EnumValue<ExposureMode> EXPOSURE_ITEMS;
    public static final ModConfigSpec.EnumValue<ExposureMode> EXPOSURE_OTHER;
    public static final ModConfigSpec.BooleanValue EXPOSURE_CACHE;
    public static final ModConfigSpec.DoubleValue EXPOSURE_CACHE_GRID;

    // --- Blocks
    public static final ModConfigSpec.BooleanValue BATCH_NEIGHBOR_UPDATES;
    public static final ModConfigSpec.BooleanValue FAST_ENTITY_COLLISIONS;

    // --- Chunk loading / unloading
    public static final ModConfigSpec.BooleanValue CHUNK_BIOME_CODEC_CACHE;
    public static final ModConfigSpec.BooleanValue CHUNK_TYPE_CACHE_NO_SHRINK;
    public static final ModConfigSpec.IntValue CHUNK_MAX_SENDS_PER_TICK;

    // --- Drops
    public static final ModConfigSpec.EnumValue<DropMode> DROP_MODE;
    public static final ModConfigSpec.IntValue DROP_MERGE_CELL;
    public static final ModConfigSpec.IntValue DROP_MAX_ENTITIES_PER_TICK;

    // --- Client
    public static final ModConfigSpec.IntValue CLIENT_MAX_EXPLOSION_EFFECTS;
    public static final ModConfigSpec.IntValue CLIENT_MAX_TNT_SMOKE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Merging of primed TNT entities that are close to each other").push("merge");
        MERGE_ENABLED = b.comment("Merge nearby primed TNT into one entity with a counter").define("enabled", true);
        MERGE_RADIUS = b.comment("Grid cell size (blocks): TNT in the same cell merge into one at their center of mass",
                        "(the grid shifts by half a cell every other pass)").defineInRange("radius", 3.0, 0.1, 16.0);
        MERGE_FUSE_TOLERANCE = b.comment("Max fuse difference (ticks) to merge; merged TNT keeps the smaller fuse")
                .defineInRange("fuseTolerance", 10, 0, 80);
        MERGE_MAX_COUNT = b.comment("Max number of TNT represented by one merged entity").defineInRange("maxCount", 64, 2, 4096);
        MERGE_INTERVAL = b.comment("Run the merge pass every N ticks").defineInRange("interval", 2, 1, 20);
        MERGE_MODE = b.comment("How a merged TNT explodes:",
                        "SCALE  - one explosion, radius = 4 * cbrt(count) (destroyed volume ~ count)",
                        "REPEAT - 'count' vanilla explosions at the same point (closer to vanilla, slower)")
                .defineEnum("mode", MergeMode.SCALE);
        MERGE_MAX_RADIUS = b.comment("SCALE mode: max radius of a merged explosion").defineInRange("maxRadius", 16.0, 4.0, 64.0);
        MERGE_MAX_REPEAT = b.comment("REPEAT mode: max explosions produced by one merged TNT").defineInRange("maxRepeat", 32, 1, 4096);
        b.pop();

        b.comment("Batching of TNT explosions per tick with parallel block ray computation").push("batch");
        BATCH_ENABLED = b.comment("Collect TNT explosions during the tick and resolve them at the end of the level tick.",
                        "Block rays are computed in parallel on a snapshot of the world; explosions of one tick",
                        "do not see each other's block damage while rays are cast.")
                .define("enabled", true);
        BATCH_THREADS = b.comment("Worker threads, 0 = (CPU cores - 1)").defineInRange("threads", 0, 0, 256);
        BATCH_PARALLEL_THRESHOLD = b.comment("Use worker threads only when at least this many explosions are queued in a tick")
                .defineInRange("parallelThreshold", 4, 1, 100000);
        BATCH_TICK_BUDGET_MS = b.comment("Max time (ms) per level tick spent applying queued explosions; the rest waits",
                        "for the next tick (keeps TPS up, the chain reaction takes more ticks). 0 = unlimited")
                .defineInRange("tickBudgetMs", 25, 0, 10000);
        BATCH_SLICE_SIZE = b.comment("Explosions computed and applied together; the budget is checked between slices.",
                        "Later slices see block damage of earlier ones")
                .defineInRange("sliceSize", 32, 1, 100000);
        b.pop();

        b.comment("Entity exposure (getSeenPercent) used for explosion knockback",
                "FULL - vanilla ray grid, SINGLE_RAY - one ray from the entity center, NONE - always fully exposed").push("exposure");
        EXPOSURE_TNT = b.defineEnum("primedTnt", ExposureMode.SINGLE_RAY);
        EXPOSURE_ITEMS = b.defineEnum("items", ExposureMode.SINGLE_RAY);
        EXPOSURE_OTHER = b.comment("Players, mobs and everything else").defineEnum("other", ExposureMode.FULL);
        EXPOSURE_CACHE = b.comment("Cache exposure per (explosion point, entity) within one tick").define("cache", true);
        EXPOSURE_CACHE_GRID = b.comment("Explosion points closer than this (blocks) share cached exposure; 0 = exact")
                .defineInRange("cacheGrid", 0.5, 0.0, 4.0);
        b.pop();

        b.push("blocks");
        BATCH_NEIGHBOR_UPDATES = b.comment("Remove exploded blocks without per-block neighbor/shape updates,",
                        "then update only the border of the crater once per explosion")
                .define("batchNeighborUpdates", true);
        b.pop();

        b.push("entities");
        FAST_ENTITY_COLLISIONS = b.comment("Primed TNT and items skip the entity collision scan when no collidable entity",
                        "(boat, minecart, shulker...) is nearby. Same result as vanilla, removes O(N^2) for dense TNT")
                .define("fastEntityCollisions", true);
        b.pop();

        b.comment("Chunk loading/unloading smoothing (players moving fast through the world)").push("chunks");
        CHUNK_BIOME_CODEC_CACHE = b.comment("Build the biome codec used by chunk save/load once instead of for every chunk")
                .define("biomeCodecCache", true);
        CHUNK_TYPE_CACHE_NO_SHRINK = b.comment("Stop the chunk type cache of ChunkMap from rebuilding its table on unloads (needs restart)")
                .define("chunkTypeCacheNoShrink", true);
        CHUNK_MAX_SENDS_PER_TICK = b.comment("Max chunk packets sent to one player per tick (vanilla: up to 64). 0 = vanilla")
                .defineInRange("maxSendsPerPlayerPerTick", 16, 0, 64);
        b.pop();

        b.comment("Item drops from explosions").push("drops");
        DROP_MODE = b.comment("VANILLA - unchanged, MERGE - merge drops of all explosions in a tick per area, NONE - no drops")
                .defineEnum("mode", DropMode.MERGE);
        DROP_MERGE_CELL = b.comment("MERGE: size (blocks) of the area whose drops are merged together").defineInRange("mergeCell", 8, 1, 64);
        DROP_MAX_ENTITIES_PER_TICK = b.comment("MERGE: max item entities spawned from explosions per tick per level, 0 = unlimited;",
                        "drops over the limit are deleted")
                .defineInRange("maxEntitiesPerTick", 512, 0, 1_000_000);
        b.pop();
        COMMON_SPEC = b.build();

        ModConfigSpec.Builder c = new ModConfigSpec.Builder();
        c.push("client");
        CLIENT_MAX_EXPLOSION_EFFECTS = c.comment("Max explosions per tick that get sound, particles and client-side block removal;",
                        "the rest only apply knockback (blocks are still updated by the server)")
                .defineInRange("maxExplosionEffectsPerTick", 16, 0, 100000);
        CLIENT_MAX_TNT_SMOKE = c.comment("Max primed TNT smoke particles per tick").defineInRange("maxTntSmokePerTick", 256, 0, 1_000_000);
        c.pop();
        CLIENT_SPEC = c.build();
    }

    private Config() {}
}
