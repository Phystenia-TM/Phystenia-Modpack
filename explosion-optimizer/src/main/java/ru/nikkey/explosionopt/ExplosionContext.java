package ru.nikkey.explosionopt;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Server-thread-only state shared between the batcher and the mixins. */
public final class ExplosionContext {
    private ExplosionContext() {}

    // ---------------------------------------------------------------- precomputed block lists

    @Nullable private static Entity offeredSource;
    @Nullable private static List<BlockPos> offeredBlocks;

    static void offer(Entity source, List<BlockPos> blocks) {
        offeredSource = source;
        offeredBlocks = blocks;
    }

    static void clearOffer() {
        offeredSource = null;
        offeredBlocks = null;
    }

    /** Returns the block list computed by the batcher for an explosion caused by {@code source}, once. */
    @Nullable
    public static List<BlockPos> take(@Nullable Entity source) {
        if (offeredBlocks == null || source == null || source != offeredSource) return null;
        List<BlockPos> blocks = offeredBlocks;
        clearOffer();
        return blocks;
    }

    // ---------------------------------------------------------------- batched neighbor updates

    private static final class Removals {
        final ServerLevel level;
        final Long2ObjectOpenHashMap<BlockState> removed = new Long2ObjectOpenHashMap<>();

        Removals(ServerLevel level) {
            this.level = level;
        }
    }

    private static final ArrayDeque<Removals> STACK = new ArrayDeque<>();
    private static volatile int depth;

    public static void beginRemovals(ServerLevel level) {
        STACK.push(new Removals(level));
        depth = STACK.size();
    }

    /** @param apply false when finalizeExplosion threw; then pending updates are dropped. */
    public static void endRemovals(boolean apply) {
        Removals r = STACK.poll();
        depth = STACK.size();
        if (r == null || !apply) return;
        applyBorderUpdates(r);
    }

    /** Called from Level#setBlock: strips neighbor and shape updates from block removals done by an explosion. */
    public static int modifyFlags(Level level, BlockPos pos, BlockState newState, int flags) {
        if (depth == 0 || level.isClientSide) return flags;
        Removals top = STACK.peek();
        if (top == null || top.level != level || !newState.isAir() || (flags & 1) == 0) return flags;
        BlockState old = level.getBlockState(pos);
        if (old.isAir()) return flags;
        top.removed.putIfAbsent(pos.asLong(), old);
        return (flags & ~1) | 16;
    }

    private static void applyBorderUpdates(Removals r) {
        ServerLevel level = r.level;
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (Long2ObjectMap.Entry<BlockState> e : r.removed.long2ObjectEntrySet()) {
            BlockPos pos = BlockPos.of(e.getLongKey());
            boolean border = false;
            for (Direction d : Direction.values()) {
                n.setWithOffset(pos, d);
                if (!r.removed.containsKey(n.asLong())) {
                    border = true;
                    break;
                }
            }
            if (!border) continue;
            BlockState old = e.getValue();
            BlockState now = level.getBlockState(pos);
            Block oldBlock = old.getBlock();
            // same calls vanilla Level#markAndNotifyBlock makes for flags = 3
            level.updateNeighborsAt(pos, oldBlock);
            old.updateIndirectNeighbourShapes(level, pos, 2, 511);
            now.updateNeighbourShapes(level, pos, 2, 511);
            now.updateIndirectNeighbourShapes(level, pos, 2, 511);
        }
    }

    /** Safety net: never carry state between ticks. */
    static void resetStaleState() {
        if (!STACK.isEmpty()) {
            ExplosionOpt.LOGGER.warn("Discarding {} unfinished explosion update batches", STACK.size());
            STACK.clear();
            depth = 0;
        }
        clearOffer();
    }
}
