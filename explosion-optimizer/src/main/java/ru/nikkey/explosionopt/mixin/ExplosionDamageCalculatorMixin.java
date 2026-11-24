package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.nikkey.explosionopt.ExposureHelper;

/**
 * Vanilla computes exposure a second time for the damage amount. Route it through the same
 * helper, so damage and knockback share one (cached / cheaper) computation.
 */
@Mixin(ExplosionDamageCalculator.class)
public abstract class ExplosionDamageCalculatorMixin {
    @WrapOperation(method = "getEntityDamageAmount", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Explosion;getSeenPercent(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)F"))
    private float explosionopt$exposure(Vec3 center, Entity entity, Operation<Float> original) {
        return ExposureHelper.getSeenPercent(center, entity, () -> original.call(center, entity));
    }
}
