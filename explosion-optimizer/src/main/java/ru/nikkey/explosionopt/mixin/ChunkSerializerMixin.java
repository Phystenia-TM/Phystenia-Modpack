package ru.nikkey.explosionopt.mixin;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.nikkey.explosionopt.Config;
import ru.nikkey.explosionopt.chunk.BiomeCodecCache;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {
    @Inject(method = "makeBiomeCodec", at = @At("HEAD"), cancellable = true)
    private static void explosionopt$cachedBiomeCodec(Registry<Biome> registry,
                                                       CallbackInfoReturnable<Codec<PalettedContainerRO<Holder<Biome>>>> cir) {
        if (!Config.CHUNK_BIOME_CODEC_CACHE.get()) return;
        Codec<PalettedContainerRO<Holder<Biome>>> cached = BiomeCodecCache.get(registry);
        if (cached != null) cir.setReturnValue(cached);
    }

    @Inject(method = "makeBiomeCodec", at = @At("RETURN"))
    private static void explosionopt$storeBiomeCodec(Registry<Biome> registry,
                                                      CallbackInfoReturnable<Codec<PalettedContainerRO<Holder<Biome>>>> cir) {
        if (Config.CHUNK_BIOME_CODEC_CACHE.get()) BiomeCodecCache.put(registry, cir.getReturnValue());
    }
}
