package ru.nikkey.explosionopt.chunk;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;

/**
 * Long2ByteOpenHashMap that only grows. ChunkMap#chunkTypeCache gets one put and one remove per chunk
 * load/unload; while a player flies its size oscillates around the shrink threshold and fastutil
 * keeps rebuilding the whole table. The cache only holds loaded chunks, so never shrinking costs a few KB.
 */
public final class NoShrinkLong2ByteMap extends Long2ByteOpenHashMap {
    @Override
    protected void rehash(int newN) {
        if (newN < this.n) return;
        super.rehash(newN);
    }
}
