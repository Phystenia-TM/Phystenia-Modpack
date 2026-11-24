package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.nikkey.explosionopt.TntMerger;

@Mixin(TntBlock.class)
public abstract class TntBlockMixin {
    /** TNT blocks primed by an explosion merge into TNT spawned nearby in the same tick instead of becoming new entities. */
    @WrapOperation(method = "wasExploded", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean explosionopt$mergeOnSpawn(Level level, Entity entity, Operation<Boolean> original) {
        if (level instanceof ServerLevel serverLevel && entity instanceof PrimedTnt tnt && TntMerger.mergeOnSpawn(serverLevel, tnt)) {
            return true;
        }
        return original.call(level, entity);
    }
}
