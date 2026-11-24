package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.nikkey.explosionopt.ClientBudget;
import ru.nikkey.explosionopt.Config;
import ru.nikkey.explosionopt.ExplosionBatcher;
import ru.nikkey.explosionopt.MergeableTnt;
import ru.nikkey.explosionopt.TntMerger;

@Mixin(PrimedTnt.class)
public abstract class PrimedTntMixin extends Entity implements MergeableTnt {
    @Unique private static final String COUNT_TAG = "explosionopt:count";
    @Unique private int explosionopt$count = 1;

    @Shadow private boolean usedPortal;

    @Shadow public abstract int getFuse();

    @Shadow public abstract void setFuse(int life);

    protected PrimedTntMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    // ------------------------------------------------------------------ merging

    /** Registers for the per-tick grid merge pass (see TntMerger). Exploding TNT is discarded before the pass. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void explosionopt$registerForMerge(CallbackInfo ci) {
        if (!(this.level() instanceof ServerLevel level) || this.isRemoved() || (Object) this.getClass() != PrimedTnt.class) return;
        if (this.explosionopt$count >= Config.MERGE_MAX_COUNT.get() || !TntMerger.isMergeTick(level)) return;
        TntMerger.register(level, (PrimedTnt) (Object) this);
    }

    @Override
    public int explosionopt$getCount() {
        return this.explosionopt$count;
    }

    @Override
    public void explosionopt$absorb(PrimedTnt other) {
        PrimedTntMixin o = (PrimedTntMixin) (Object) other;
        // move to the count-weighted center of mass and average the velocity
        double a = this.explosionopt$count, b = o.explosionopt$count, sum = a + b;
        this.setPos((this.getX() * a + other.getX() * b) / sum,
                (this.getY() * a + other.getY() * b) / sum,
                (this.getZ() * a + other.getZ() * b) / sum);
        this.setDeltaMovement(this.getDeltaMovement().scale(a / sum).add(other.getDeltaMovement().scale(b / sum)));
        this.explosionopt$count += o.explosionopt$count;
        if (other.getFuse() < this.getFuse()) this.setFuse(other.getFuse());
        this.usedPortal |= o.usedPortal;
        other.discard();
    }

    // ------------------------------------------------------------------ explosion

    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void explosionopt$explode(CallbackInfo ci) {
        if (!(this.level() instanceof ServerLevel level)) return;
        boolean batch = Config.BATCH_ENABLED.get() && (Object) this.getClass() == PrimedTnt.class;
        int count = this.explosionopt$count;
        if (!batch && count <= 1) return; // plain vanilla

        float radius = 4.0F;
        int repeat = 1;
        if (count > 1) {
            if (Config.MERGE_MODE.get() == Config.MergeMode.SCALE) {
                radius = (float) Math.min(4.0 * Math.cbrt(count), Config.MERGE_MAX_RADIUS.get());
            } else {
                repeat = Math.min(count, Config.MERGE_MAX_REPEAT.get());
            }
        }

        PrimedTnt self = (PrimedTnt) (Object) this;
        double x = this.getX(), y = this.getY(0.0625), z = this.getZ();
        for (int i = 0; i < repeat; i++) {
            if (batch) {
                ExplosionBatcher.enqueue(level, new ExplosionBatcher.Pending(self, x, y, z, radius, this.usedPortal));
            } else {
                level.explode(self, Explosion.getDefaultDamageSource(level, self),
                        this.usedPortal ? PrimedTntAccessor.explosionopt$getUsedPortalCalculator() : null,
                        x, y, z, radius, false, Level.ExplosionInteraction.TNT);
            }
        }
        ci.cancel();
    }

    // ------------------------------------------------------------------ save / load

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void explosionopt$save(CompoundTag tag, CallbackInfo ci) {
        if (this.explosionopt$count > 1) tag.putInt(COUNT_TAG, this.explosionopt$count);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void explosionopt$load(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains(COUNT_TAG)) this.explosionopt$count = Math.max(1, tag.getInt(COUNT_TAG));
    }

    // ------------------------------------------------------------------ client smoke limit

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void explosionopt$limitSmoke(Level level, ParticleOptions particle, double x, double y, double z,
                                         double dx, double dy, double dz, Operation<Void> original) {
        if (!level.isClientSide || ClientBudget.allowSmoke(level)) {
            original.call(level, particle, x, y, z, dx, dy, dz);
        }
    }
}
