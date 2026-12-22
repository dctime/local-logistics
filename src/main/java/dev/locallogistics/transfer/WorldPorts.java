package dev.locallogistics.transfer;

import dev.locallogistics.Config;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Node;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

/** The blocks of a bound place as part of the world: they can be broken for what they drop, or placed. */
final class WorldPorts {
    /** What breaks blocks: whatever drops with a good pickaxe drops. */
    private static final ItemStack TOOL = new ItemStack(Items.NETHERITE_PICKAXE);

    private WorldPorts() {}

    static ItemStack itemOf(BlockState state) {
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** How many blocks of the place match the entry. Very large places only count part of their blocks. */
    static long countBlocks(Network network, Node node, Entry entry) {
        ServerLevel level = network.level();
        long[] count = {0};
        for (BlockPos pos : network.sweep(node, 3, 65536)) {
            ItemStack item = itemOf(level.getBlockState(pos));
            if (!item.isEmpty() && entry.matcher().test(item)) {
                count[0]++;
            }
        }
        return count[0];
    }

    static final class Breaker extends Provider {
        @Override
        protected boolean freshCount() {
            return false;
        }

        private final Network network;
        private final Node place;

        Breaker(Network network, Node node, List<Entry> entries) {
            super(node, entries);
            this.network = network;
            this.place = node;
        }

        @Override
        public void offers(List<Offer> out) {}

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            return 0;
        }

        @Override
        protected long count(Entry entry) {
            return countBlocks(network, place, entry);
        }

        boolean breakBlocks(Router router, List<Receiver> receivers) {
            ServerLevel level = network.level();
            boolean moved = false;
            for (BlockPos pos : network.sweep(place, 0, Config.worldBlocksPerTick())) {
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || pos.equals(network.hubPos()) || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) {
                    continue;
                }
                ItemStack item = itemOf(state);
                Entry entry = item.isEmpty() ? null : FaceRules.first(entries, item);
                if (entry == null || budget(entry) <= 0) {
                    continue;
                }
                List<ItemStack> drops = merge(Block.getDrops(state, level, pos, null, null, TOOL));
                if (drops.isEmpty()) {
                    continue;
                }
                boolean fits = true;
                for (ItemStack drop : drops) {
                    fits &= router.room(node, drop.copyWithCount(1), drop.getCount(), receivers) >= drop.getCount();
                }
                if (!fits) {
                    continue;
                }
                // At once and without the crumbling: the line to the icosahedron is the effect. One sound for all.
                if (!moved) {
                    SoundType sound = state.getSoundType(level, pos, null);
                    level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2F, sound.getPitch() * 0.8F);
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                spend(entry, 1);
                for (ItemStack drop : drops) {
                    long done = router.deliverHand(new Router.Hand(node, center, drop.getCount()), drop.copyWithCount(1), drop.getCount(), receivers);
                    if (done < drop.getCount()) {
                        Block.popResource(level, pos, drop.copyWithCount((int) (drop.getCount() - done)));
                    }
                }
                moved = true;
            }
            return moved;
        }

        private static List<ItemStack> merge(List<ItemStack> drops) {
            List<ItemStack> merged = new ArrayList<>();
            outer:
            for (ItemStack drop : drops) {
                if (drop.isEmpty()) {
                    continue;
                }
                for (ItemStack there : merged) {
                    if (ItemStack.isSameItemSameComponents(there, drop)) {
                        there.grow(drop.getCount());
                        continue outer;
                    }
                }
                merged.add(drop.copy());
            }
            return merged;
        }
    }

    static final class Placer extends Receiver {
        @Override
        protected boolean freshCount() {
            return false;
        }

        private final Network network;
        private final Node place;
        private List<BlockPos> free;

        Placer(Network network, Node node, List<Entry> entries) {
            super(node, entries);
            this.network = network;
            this.place = node;
        }

        @Override
        public boolean wants(Object key) {
            return key instanceof ItemStack stack && stack.getItem() instanceof BlockItem && super.wants(key);
        }

        @Override
        protected long count(Entry entry) {
            return countBlocks(network, place, entry);
        }

        private List<BlockPos> free() {
            if (free == null) {
                ServerLevel level = network.level();
                free = new ArrayList<>();
                for (BlockPos pos : network.sweep(place, 1, Config.worldBlocksPerTick())) {
                    BlockState state = level.getBlockState(pos);
                    if ((state.isAir() || state.canBeReplaced()) && !pos.equals(network.hubPos())) {
                        free.add(pos);
                    }
                }
            }
            return free;
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            List<BlockPos> free = free();
            if (simulate) {
                return Math.min(amount, free.size());
            }
            ServerLevel level = network.level();
            ItemStack stack = (ItemStack) key;
            Block block = ((BlockItem) stack.getItem()).getBlock();
            long placed = 0;
            while (placed < amount && !free.isEmpty()) {
                BlockPos pos = free.removeFirst();
                BlockState state = block.getStateForPlacement(new DirectionalPlaceContext(level, pos, Direction.DOWN, stack, Direction.UP));
                if (state == null || !state.canSurvive(level, pos) || !level.isUnobstructed(state, pos, CollisionContext.empty())) {
                    continue;
                }
                if (level.setBlock(pos, state, Block.UPDATE_ALL)) {
                    if (placed == 0) {
                        SoundType sound = state.getSoundType(level, pos, null);
                        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2F, sound.getPitch() * 0.8F);
                    }
                    placed++;
                }
            }
            return placed;
        }
    }
}
