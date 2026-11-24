package ru.nikkey.explosionopt;

import net.minecraft.world.level.Level;

/** Per-tick limits for client side explosion effects. Client thread only. */
public final class ClientBudget {
    private ClientBudget() {}

    private static long tick = Long.MIN_VALUE;
    private static int explosions;
    private static int smoke;

    private static void roll(Level level) {
        long t = level.getGameTime();
        if (t != tick) {
            tick = t;
            explosions = 0;
            smoke = 0;
        }
    }

    public static boolean allowExplosionEffects(Level level) {
        roll(level);
        return explosions++ < Config.CLIENT_MAX_EXPLOSION_EFFECTS.get();
    }

    public static boolean allowSmoke(Level level) {
        roll(level);
        return smoke++ < Config.CLIENT_MAX_TNT_SMOKE.get();
    }
}
