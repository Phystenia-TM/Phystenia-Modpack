package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.nikkey.explosionopt.Config;
import ru.nikkey.explosionopt.DropCollector;
import ru.nikkey.explosionopt.ExplosionContext;
import ru.nikkey.explosionopt.ExposureHelper;

@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow @Final private Level level;
    @Shadow @Final private double x;
    @Shadow @Final private double y;
    @Shadow @Final private double z;
    @Shadow @Final @Nullable private Entity source;
    @Shadow @Final private float radius;
    @Shadow @Final private DamageSource damageSource;
    @Shadow @Final private ExplosionDamageCalculator damageCalculator;
    @Shadow @Final private ObjectArrayList<BlockPos> toBlow;
    @Shadow @Final private Map<Player, Vec3> hitPlayers;

    @Shadow public abstract boolean interactsWithBlocks();

    /** Batched TNT explosion: block list already computed in parallel, only the entity part runs here. */
    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void explosionopt$usePrecomputedBlocks(CallbackInfo ci) {
        if (this.level.isClientSide) return;
        List<BlockPos> blocks = ExplosionContext.take(this.source);
        if (blocks == null) return;
        this.level.gameEvent(this.source, GameEvent.EXPLODE, new Vec3(this.x, this.y, this.z));
        this.toBlow.addAll(blocks);
        this.explosionopt$affectEntities();
        ci.cancel();
    }

    /** Copy of the entity part of vanilla Explosion#explode (including NeoForge hooks) with the cheaper exposure. */
    @Unique
    private void explosionopt$affectEntities() {
        Explosion self = (Explosion) (Object) this;
        float f2 = this.radius * 2.0F;
        int k1 = Mth.floor(this.x - (double) f2 - 1.0);
        int l1 = Mth.floor(this.x + (double) f2 + 1.0);
        int i2 = Mth.floor(this.y - (double) f2 - 1.0);
        int i1 = Mth.floor(this.y + (double) f2 + 1.0);
        int j2 = Mth.floor(this.z - (double) f2 - 1.0);
        int j1 = Mth.floor(this.z + (double) f2 + 1.0);
        List<Entity> list = this.level.getEntities(this.source, new AABB(k1, i2, j2, l1, i1, j1));
        net.neoforged.neoforge.event.EventHooks.onExplosionDetonate(this.level, self, list, f2);
        Vec3 vec3 = new Vec3(this.x, this.y, this.z);

        for (Entity entity : list) {
            if (entity.ignoreExplosion(self)) continue;
            double d11 = Math.sqrt(entity.distanceToSqr(vec3)) / (double) f2;
            if (d11 > 1.0) continue;
            double d5 = entity.getX() - this.x;
            double d7 = (entity instanceof PrimedTnt ? entity.getY() : entity.getEyeY()) - this.y;
            double d9 = entity.getZ() - this.z;
            double d12 = Math.sqrt(d5 * d5 + d7 * d7 + d9 * d9);
            if (d12 == 0.0) continue;
            d5 /= d12;
            d7 /= d12;
            d9 /= d12;
            if (this.damageCalculator.shouldDamageEntity(self, entity)) {
                entity.hurt(this.damageSource, this.damageCalculator.getEntityDamageAmount(self, entity));
            }

            double d13 = (1.0 - d11)
                    * (double) ExposureHelper.getSeenPercent(vec3, entity, () -> Explosion.getSeenPercent(vec3, entity))
                    * (double) this.damageCalculator.getKnockbackMultiplier(entity);
            double d10 = entity instanceof LivingEntity living
                    ? d13 * (1.0 - living.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE))
                    : d13;
            Vec3 vec31 = new Vec3(d5 * d10, d7 * d10, d9 * d10);
            vec31 = net.neoforged.neoforge.event.EventHooks.getExplosionKnockback(this.level, self, entity, vec31);
            entity.setDeltaMovement(entity.getDeltaMovement().add(vec31));
            if (entity instanceof Player player
                    && !player.isSpectator()
                    && (!player.isCreative() || !player.getAbilities().flying)) {
                this.hitPlayers.put(player, vec31);
            }
            entity.onExplosionHit(this.source);
        }
    }

    /** Non-batched explosions still get the cheaper / cached exposure. */
    @WrapOperation(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Explosion;getSeenPercent(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)F"))
    private float explosionopt$exposure(Vec3 center, Entity entity, Operation<Float> original) {
        return ExposureHelper.getSeenPercent(center, entity, () -> original.call(center, entity));
    }

    /** Remove blocks without per-block neighbor updates, then update the crater border once. */
    @WrapMethod(method = "finalizeExplosion")
    private void explosionopt$batchNeighborUpdates(boolean spawnParticles, Operation<Void> original) {
        if (this.level.isClientSide || !(this.level instanceof ServerLevel serverLevel)
                || !this.interactsWithBlocks() || !Config.BATCH_NEIGHBOR_UPDATES.get()) {
            original.call(spawnParticles);
            return;
        }
        ExplosionContext.beginRemovals(serverLevel);
        boolean ok = false;
        try {
            original.call(spawnParticles);
            ok = true;
        } finally {
            ExplosionContext.endRemovals(ok);
        }
    }

    /** Explosion drops: vanilla, merged per area at the end of the tick, or none. */
    @WrapOperation(method = "finalizeExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V"))
    private void explosionopt$drops(Level level, BlockPos pos, ItemStack stack, Operation<Void> original) {
        if (level instanceof ServerLevel serverLevel) {
            switch (Config.DROP_MODE.get()) {
                case NONE -> {
                    return;
                }
                case MERGE -> {
                    DropCollector.add(serverLevel, pos, stack);
                    return;
                }
                default -> {
                }
            }
        }
        original.call(level, pos, stack);
    }
}
