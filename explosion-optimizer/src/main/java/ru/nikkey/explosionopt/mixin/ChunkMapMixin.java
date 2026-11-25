package ru.nikkey.explosionopt.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.nikkey.explosionopt.Config;
import ru.nikkey.explosionopt.chunk.NoShrinkLong2ByteMap;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    /** chunkTypeCache: never shrink (see NoShrinkLong2ByteMap). */
    @ModifyExpressionValue(method = "<init>", at = @At(value = "NEW", target = "it/unimi/dsi/fastutil/longs/Long2ByteOpenHashMap"))
    private Long2ByteOpenHashMap explosionopt$noShrinkChunkTypeCache(Long2ByteOpenHashMap original) {
        return Config.CHUNK_TYPE_CACHE_NO_SHRINK.get() ? new NoShrinkLong2ByteMap() : original;
    }
}
