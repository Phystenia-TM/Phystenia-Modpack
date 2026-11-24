package ru.nikkey.explosionopt;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** Collects explosion drops during a tick and spawns them merged per area at the end of the level tick. */
public final class DropCollector {
    private DropCollector() {}

    private static final class Drop {
        final BlockPos pos;
        final ItemStack stack;

        Drop(BlockPos pos, ItemStack stack) {
            this.pos = pos;
            this.stack = stack;
        }
    }

    private static final Map<ServerLevel, Long2ObjectLinkedOpenHashMap<List<Drop>>> DROPS = new IdentityHashMap<>();

    public static void add(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (stack.isEmpty()) return;
        int cell = Config.DROP_MERGE_CELL.get();
        long key = BlockPos.asLong(Math.floorDiv(pos.getX(), cell), Math.floorDiv(pos.getY(), cell), Math.floorDiv(pos.getZ(), cell));
        List<Drop> list = DROPS.computeIfAbsent(level, l -> new Long2ObjectLinkedOpenHashMap<>()).computeIfAbsent(key, k -> new ArrayList<>(4));
        ItemStack rest = stack.copy();
        for (Drop d : list) {
            if (!ItemStack.isSameItemSameComponents(d.stack, rest)) continue;
            int space = d.stack.getMaxStackSize() - d.stack.getCount();
            if (space <= 0) continue;
            int moved = Math.min(space, rest.getCount());
            d.stack.grow(moved);
            rest.shrink(moved);
            if (rest.isEmpty()) return;
        }
        list.add(new Drop(pos.immutable(), rest));
    }

    static void flush(ServerLevel level) {
        Long2ObjectLinkedOpenHashMap<List<Drop>> cells = DROPS.remove(level);
        if (cells == null) return;
        int max = Config.DROP_MAX_ENTITIES_PER_TICK.get();
        int spawned = 0;
        for (List<Drop> list : cells.values()) {
            for (Drop d : list) {
                if (max > 0 && spawned >= max) return;
                Block.popResource(level, d.pos, d.stack);
                spawned++;
            }
        }
    }

    static void clearAll() {
        DROPS.clear();
    }
}
