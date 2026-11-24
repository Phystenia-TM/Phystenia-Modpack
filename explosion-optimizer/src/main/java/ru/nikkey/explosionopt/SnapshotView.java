package ru.nikkey.explosionopt;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/**
 * Read-only view over already loaded chunks, safe to read from worker threads while the
 * server thread is blocked waiting for them (nothing writes to the chunks meanwhile).
 * Chunks that are not loaded behave like an indestructible wall.
 */
final class SnapshotView implements BlockGetter {
    private static final BlockState WALL = Blocks.BEDROCK.defaultBlockState();
    private static final BlockState VOID = Blocks.VOID_AIR.defaultBlockState();

    private final Long2ObjectMap<LevelChunk> chunks;
    private final int minY;
    private final int height;
    private long lastKey = Long.MIN_VALUE;
    private LevelChunk last;

    SnapshotView(Long2ObjectMap<LevelChunk> chunks, int minY, int height) {
        this.chunks = chunks;
        this.minY = minY;
        this.height = height;
    }

    @Nullable
    private LevelChunk chunk(BlockPos pos) {
        long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        if (key != lastKey) {
            lastKey = key;
            last = chunks.get(key);
        }
        return last;
    }

    private boolean outside(BlockPos pos) {
        int y = pos.getY();
        return y < minY || y >= minY + height;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        if (outside(pos)) return VOID;
        LevelChunk c = chunk(pos);
        return c == null ? WALL : c.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        if (outside(pos)) return Fluids.EMPTY.defaultFluidState();
        LevelChunk c = chunk(pos);
        return c == null ? Fluids.EMPTY.defaultFluidState() : c.getFluidState(pos);
    }

    /** Block entities are not exposed: LevelChunk#getBlockEntity mutates internal maps and is not thread safe. */
    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public int getMinBuildHeight() {
        return minY;
    }
}
