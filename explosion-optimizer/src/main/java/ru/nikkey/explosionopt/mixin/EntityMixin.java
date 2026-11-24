package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.nikkey.explosionopt.CollidableIndex;
import ru.nikkey.explosionopt.Config;

@Mixin(Entity.class)
public abstract class EntityMixin {
    /** TNT and items: skip the entity collision scan when no collidable entity is nearby (same result, no O(N^2)). */
    @WrapOperation(method = "collide", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<VoxelShape> explosionopt$fastEntityCollisions(Level level, Entity entity, AABB box, Operation<List<VoxelShape>> original) {
        if ((entity instanceof PrimedTnt || entity instanceof ItemEntity)
                && level instanceof ServerLevel serverLevel
                && Config.FAST_ENTITY_COLLISIONS.get()
                && !CollidableIndex.mayCollide(serverLevel, box)) {
            return List.of();
        }
        return original.call(level, entity, box);
    }
}
