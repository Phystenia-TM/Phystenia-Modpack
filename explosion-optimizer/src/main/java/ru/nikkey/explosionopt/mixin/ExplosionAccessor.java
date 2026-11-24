package ru.nikkey.explosionopt.mixin;

import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Explosion.class)
public interface ExplosionAccessor {
    @Accessor("damageCalculator")
    ExplosionDamageCalculator explosionopt$getDamageCalculator();
}
