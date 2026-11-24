package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import ru.nikkey.explosionopt.ExplosionContext;

@Mixin(Level.class)
public abstract class LevelMixin {
    @ModifyVariable(
            method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int explosionopt$stripNeighborUpdates(int flags,
                                                  @Local(argsOnly = true) BlockPos pos,
                                                  @Local(argsOnly = true) BlockState state) {
        return ExplosionContext.modifyFlags((Level) (Object) this, pos, state, flags);
    }
}
