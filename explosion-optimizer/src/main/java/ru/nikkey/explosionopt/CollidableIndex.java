package ru.nikkey.explosionopt;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * Per-tick index of entity sections that contain entities other entities can collide with
 * ({@link Entity#canBeCollidedWith()}: boats, minecarts, shulkers...). Lets TNT and items skip the
 * entity collision lookup, which otherwise scans every entity of the section (O(N^2) for dense TNT).
 * Server thread only.
 */
public final class CollidableIndex {
    private CollidableIndex() {}

    private static ServerLevel indexedLevel;
    private static long indexedTick = Long.MIN_VALUE;
    private static final LongOpenHashSet SECTIONS = new LongOpenHashSet();

    /** True if the box (inflated by a margin for entities that moved this tick) may touch a collidable entity. */
    public static boolean mayCollide(ServerLevel level, AABB box) {
        long tick = level.getGameTime();
        if (level != indexedLevel || tick != indexedTick) {
            rebuild(level);
            indexedLevel = level;
            indexedTick = tick;
        }
        if (SECTIONS.isEmpty()) return false;
        int minX = SectionPos.blockToSectionCoord(box.minX - 4), maxX = SectionPos.blockToSectionCoord(box.maxX + 4);
        int minY = SectionPos.blockToSectionCoord(box.minY - 4), maxY = SectionPos.blockToSectionCoord(box.maxY + 4);
        int minZ = SectionPos.blockToSectionCoord(box.minZ - 4), maxZ = SectionPos.blockToSectionCoord(box.maxZ + 4);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (SECTIONS.contains(SectionPos.asLong(x, y, z))) return true;
                }
            }
        }
        return false;
    }

    private static void rebuild(ServerLevel level) {
        SECTIONS.clear();
        for (Entity e : level.getAllEntities()) {
            if (e != null && e.canBeCollidedWith()) {
                AABB b = e.getBoundingBox();
                // register every section the entity's box touches
                for (int x = SectionPos.blockToSectionCoord(b.minX); x <= SectionPos.blockToSectionCoord(b.maxX); x++) {
                    for (int y = SectionPos.blockToSectionCoord(b.minY); y <= SectionPos.blockToSectionCoord(b.maxY); y++) {
                        for (int z = SectionPos.blockToSectionCoord(b.minZ); z <= SectionPos.blockToSectionCoord(b.maxZ); z++) {
                            SECTIONS.add(SectionPos.asLong(x, y, z));
                        }
                    }
                }
            }
        }
    }
}
