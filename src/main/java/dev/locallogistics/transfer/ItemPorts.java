package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Node;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Faces of blocks that hold items. */
final class ItemPorts {
    private ItemPorts() {}

    private static Entry entryFor(List<Entry> entries, ItemStack stack, int slot) {
        for (Entry entry : entries) {
            if (entry.allows(slot) && entry.matcher().test(stack)) {
                return entry;
            }
        }
        return null;
    }

    private static long count(List<IItemHandler> handlers, Entry entry) {
        long count = 0;
        for (IItemHandler handler : handlers) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && entry.allows(slot) && entry.matcher().test(stack)) {
                    count += stack.getCount();
                }
            }
        }
        return count;
    }

    static final class Out extends Provider {
        private final List<IItemHandler> handlers;
        private final Network network;

        Out(Network network, Node node, List<Entry> entries, List<IItemHandler> handlers) {
            super(node, entries);
            this.network = network;
            this.handlers = handlers;
        }

        @Override
        public void offers(List<Offer> out) {
            for (IItemHandler handler : handlers) {
                for (int slot = 0; slot < handler.getSlots(); slot++) {
                    ItemStack stack = handler.getStackInSlot(slot);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    Entry entry = entryFor(entries, stack, slot);
                    if (entry == null) {
                        continue;
                    }
                    long amount = Math.min(stack.getCount(), budget(entry));
                    if (amount > 0) {
                        out.add(new Offer(stack.copyWithCount(1), amount, slot, handler, entry));
                    }
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            IItemHandler handler = (IItemHandler) offer.handle();
            int wanted = (int) Math.min(Math.min(amount, budget(offer.entry())), Integer.MAX_VALUE);
            if (wanted <= 0) {
                return 0;
            }
            ItemStack got = handler.extractItem(offer.slot(), wanted, true);
            if (got.isEmpty() || !ItemStack.isSameItemSameComponents(got, (ItemStack) offer.key())) {
                return 0;
            }
            if (!simulate) {
                got = handler.extractItem(offer.slot(), got.getCount(), false);
                spend(offer.entry(), got.getCount());
            }
            return got.getCount();
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            IItemHandler handler = (IItemHandler) offer.handle();
            ItemStack rest = handler.insertItem(offer.slot(), ((ItemStack) offer.key()).copyWithCount((int) amount), false);
            rest = ItemHandlerHelper.insertItemStacked(handler, rest, false);
            if (!rest.isEmpty()) {
                Block.popResource(network.level(), net.minecraft.core.BlockPos.containing(center), rest);
            }
        }

        @Override
        protected long count(Entry entry) {
            return ItemPorts.count(handlers, entry);
        }
    }

    static final class In extends Receiver {
        private final List<IItemHandler> handlers;

        In(Node node, List<Entry> entries, List<IItemHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        protected long count(Entry entry) {
            return ItemPorts.count(handlers, entry);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            ItemStack rest = ((ItemStack) key).copyWithCount((int) Math.min(amount, Integer.MAX_VALUE));
            int wanted = rest.getCount();
            // Onto stacks of the same kind first, then into empty slots.
            for (int pass = 0; pass < 2 && !rest.isEmpty(); pass++) {
                for (IItemHandler handler : handlers) {
                    for (int slot = 0; slot < handler.getSlots() && !rest.isEmpty(); slot++) {
                        if (!entry.allows(slot)) {
                            continue;
                        }
                        ItemStack there = handler.getStackInSlot(slot);
                        if (pass == 0 ? there.isEmpty() || !ItemStack.isSameItemSameComponents(there, rest) : !there.isEmpty()) {
                            continue;
                        }
                        rest = handler.insertItem(slot, rest, simulate);
                    }
                }
            }
            return wanted - rest.getCount();
        }
    }
}
