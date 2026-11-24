package ru.nikkey.explosionopt;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** Same block ray algorithm as vanilla Explosion#explode, but reading from a {@link SnapshotView}. */
final class RayCaster {
    /** Number of rays on the 16x16x16 cube shell used by vanilla. */
    static final int RAY_COUNT = 16 * 16 * 16 - 14 * 14 * 14;

    private RayCaster() {}

    /** Max distance a ray can travel for an explosion of this radius (blocks). */
    static double maxReach(float radius) {
        return radius * 1.3 / 0.22500001 * 0.3 + 1.0;
    }

    static List<BlockPos> cast(SnapshotView view, Explosion explosion, ExplosionDamageCalculator calc,
                               double x, double y, double z, float radius, float[] random) {
        LongOpenHashSet set = new LongOpenHashSet();
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        int r = 0;
        for (int j = 0; j < 16; j++) {
            for (int k = 0; k < 16; k++) {
                for (int l = 0; l < 16; l++) {
                    if (j != 0 && j != 15 && k != 0 && k != 15 && l != 0 && l != 15) continue;
                    double dx = (double) ((float) j / 15.0F * 2.0F - 1.0F);
                    double dy = (double) ((float) k / 15.0F * 2.0F - 1.0F);
                    double dz = (double) ((float) l / 15.0F * 2.0F - 1.0F);
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    dx /= len;
                    dy /= len;
                    dz /= len;
                    float f = radius * (0.7F + random[r++] * 0.6F);
                    double px = x, py = y, pz = z;
                    for (; f > 0.0F; f -= 0.22500001F) {
                        mpos.set(px, py, pz);
                        if (!inWorldBounds(view, mpos)) break;
                        BlockState state = view.getBlockState(mpos);
                        FluidState fluid = view.getFluidState(mpos);
                        BlockPos pos = mpos.immutable();
                        Optional<Float> res = calc.getBlockExplosionResistance(explosion, view, pos, state, fluid);
                        if (res.isPresent()) {
                            f -= (res.get() + 0.3F) * 0.3F;
                        }
                        // air without fluid: vanilla adds it to toBlow but onExplosionHit ignores it
                        // (only fire explosions use it, and batched TNT explosions never set fire)
                        if (f > 0.0F && (!state.isAir() || !fluid.isEmpty())
                                && calc.shouldBlockExplode(explosion, view, pos, state, f)) {
                            set.add(pos.asLong());
                        }
                        px += dx * 0.3F;
                        py += dy * 0.3F;
                        pz += dz * 0.3F;
                    }
                }
            }
        }
        List<BlockPos> out = new ArrayList<>(set.size());
        set.forEach((long p) -> out.add(BlockPos.of(p)));
        return out;
    }

    private static boolean inWorldBounds(SnapshotView view, BlockPos pos) {
        if (view.isOutsideBuildHeight(pos)) return false;
        int x = pos.getX(), z = pos.getZ();
        return x >= -30000000 && z >= -30000000 && x < 30000000 && z < 30000000;
    }
}
