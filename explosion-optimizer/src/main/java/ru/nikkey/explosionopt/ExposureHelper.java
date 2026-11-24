package ru.nikkey.explosionopt;

import java.util.HashMap;
import java.util.function.Supplier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Replacement for Explosion#getSeenPercent with cheaper modes and a per-tick cache. Server thread only. */
public final class ExposureHelper {
    private ExposureHelper() {}

    private record Key(long cx, long cy, long cz, int entityId, double ex, double ey, double ez) {}

    private static final int MAX_CACHE = 1 << 20;
    private static final HashMap<Key, Float> CACHE = new HashMap<>();
    private static Level cacheLevel;
    private static long cacheTick = Long.MIN_VALUE;

    public static float getSeenPercent(Vec3 center, Entity entity, Supplier<Float> vanilla) {
        Config.ExposureMode mode = entity instanceof PrimedTnt ? Config.EXPOSURE_TNT.get()
                : entity instanceof ItemEntity ? Config.EXPOSURE_ITEMS.get()
                : Config.EXPOSURE_OTHER.get();
        if (mode == Config.ExposureMode.NONE) return 1.0F;

        Level level = entity.level();
        if (level.isClientSide || !Config.EXPOSURE_CACHE.get()) {
            return compute(mode, center, entity, vanilla);
        }

        long tick = level.getGameTime();
        if (level != cacheLevel || tick != cacheTick || CACHE.size() > MAX_CACHE) {
            CACHE.clear();
            cacheLevel = level;
            cacheTick = tick;
        }
        double grid = Config.EXPOSURE_CACHE_GRID.get();
        long cx, cy, cz;
        if (grid <= 0) {
            cx = Double.doubleToLongBits(center.x);
            cy = Double.doubleToLongBits(center.y);
            cz = Double.doubleToLongBits(center.z);
        } else {
            cx = (long) Math.floor(center.x / grid);
            cy = (long) Math.floor(center.y / grid);
            cz = (long) Math.floor(center.z / grid);
        }
        Key key = new Key(cx, cy, cz, entity.getId(), entity.getX(), entity.getY(), entity.getZ());
        Float cached = CACHE.get(key);
        if (cached != null) return cached;
        float value = compute(mode, center, entity, vanilla);
        CACHE.put(key, value);
        return value;
    }

    private static float compute(Config.ExposureMode mode, Vec3 center, Entity entity, Supplier<Float> vanilla) {
        if (mode == Config.ExposureMode.FULL) return vanilla.get();
        Vec3 from = entity.getBoundingBox().getCenter();
        HitResult hit = entity.level().clip(new ClipContext(from, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.MISS ? 1.0F : 0.0F;
    }
}
