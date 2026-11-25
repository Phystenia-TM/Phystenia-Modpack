package ru.nikkey.explosionopt.chunk;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * Vanilla rebuilds the biome palette codec for every chunk read and write, and DataFixerUpper eagerly
 * builds the codec description string while doing so. The codec only depends on the biome registry,
 * so build it once. Chunk reads run on worker threads too, hence an immutable entry in a volatile field.
 */
public final class BiomeCodecCache {
    private BiomeCodecCache() {}

    private record Entry(Registry<Biome> registry, Codec<PalettedContainerRO<Holder<Biome>>> codec) {}

    private static volatile Entry entry;

    public static Codec<PalettedContainerRO<Holder<Biome>>> get(Registry<Biome> registry) {
        Entry e = entry;
        return e != null && e.registry() == registry ? e.codec() : null;
    }

    public static void put(Registry<Biome> registry, Codec<PalettedContainerRO<Holder<Biome>>> codec) {
        entry = new Entry(registry, codec);
    }
}
