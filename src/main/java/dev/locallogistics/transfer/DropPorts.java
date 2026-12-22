package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Node;
import java.util.List;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Items lying on the ground inside a bound place: they can be picked up, or dropped there. */
final class DropPorts {
    private DropPorts() {}

    private static List<ItemEntity> items(Network network, Node node) {
        AABB box = node.selection().box();
        return network.level().getEntitiesOfClass(ItemEntity.class, box, item -> item.isAlive() && !item.getItem().isEmpty());
    }

    private static long count(List<ItemEntity> items, Entry entry) {
        long count = 0;
        for (ItemEntity item : items) {
            if (entry.matcher().test(item.getItem())) {
                count += item.getItem().getCount();
            }
        }
        return count;
    }

    static final class Out extends Provider {
        private final Network network;
        private final List<ItemEntity> items;

        Out(Network network, Node node, List<Entry> entries) {
            super(node, entries);
            this.network = network;
            this.items = items(network, node);
        }

        @Override
        public void offers(List<Offer> out) {
            for (ItemEntity item : items) {
                if (network.droppedRecently(item)) {
                    continue;
                }
                ItemStack stack = item.getItem();
                Entry entry = FaceRules.first(entries, stack);
                if (entry == null) {
                    continue;
                }
                long amount = Math.min(stack.getCount(), budget(entry));
                if (amount > 0) {
                    out.add(new Offer(stack.copyWithCount(1), amount, 0, item, entry));
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            ItemEntity item = (ItemEntity) offer.handle();
            if (!item.isAlive() || !ItemStack.isSameItemSameComponents(item.getItem(), (ItemStack) offer.key())) {
                return 0;
            }
            int taken = (int) Math.min(Math.min(amount, budget(offer.entry())), item.getItem().getCount());
            if (!simulate && taken > 0) {
                ItemStack left = item.getItem().copy();
                left.shrink(taken);
                if (left.isEmpty()) {
                    item.discard();
                } else {
                    item.setItem(left);
                }
                spend(offer.entry(), taken);
            }
            return taken;
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            network.drop(center, ((ItemStack) offer.key()).copyWithCount((int) amount));
        }

        @Override
        protected long count(Entry entry) {
            return DropPorts.count(items, entry);
        }
    }

    private static void dropAll(Network network, Vec3 at, ItemStack stack, long amount) {
        long left = amount;
        while (left > 0) {
            int count = (int) Math.min(left, stack.getMaxStackSize());
            network.drop(at, stack.copyWithCount(count));
            left -= count;
        }
    }

    static final class In extends Receiver {
        private final Network network;
        private final Node place;

        In(Network network, Node node, List<Entry> entries) {
            super(node, entries);
            this.network = network;
            this.place = node;
        }

        @Override
        protected long count(Entry entry) {
            return DropPorts.count(items(network, place), entry);
        }

        private void dropAll(Vec3 at, ItemStack stack, long amount) {
            DropPorts.dropAll(network, at, stack, amount);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            if (simulate) {
                return amount;
            }
            ItemStack stack = (ItemStack) key;
            List<Vec3> spots = network.dropSpots(place);
            if (spots.isEmpty()) {
                AABB box = place.selection().box();
                dropAll(new Vec3(box.getCenter().x, box.minY + 0.25, box.getCenter().z), stack, amount);
                return amount;
            }
            // Spread evenly over the ground of the place: every spot the same, the rest one more each,
            // going on from where the last delivery stopped so that small amounts spread out too.
            int n = spots.size();
            long each = amount / n;
            int extra = (int) (amount % n);
            int start = network.dropCursor(place, each > 0 ? extra : (int) amount);
            for (int i = 0; i < n; i++) {
                int index = (start + i) % n;
                long here = each + (i < extra ? 1 : 0);
                if (here > 0) {
                    dropAll(spots.get(index), stack, here);
                }
            }
            return amount;
        }
    }
}
