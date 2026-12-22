package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Keys;
import dev.locallogistics.logic.Node;
import java.util.List;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** Faces of blocks that store Forge energy, which Mekanism machines offer as well. */
final class EnergyPorts {
    private EnergyPorts() {}

    private static long count(List<IEnergyStorage> storages) {
        long count = 0;
        for (IEnergyStorage storage : storages) {
            count += storage.getEnergyStored();
        }
        return count;
    }

    static final class Out extends Provider {
        private final List<IEnergyStorage> storages;

        Out(Node node, List<Entry> entries, List<IEnergyStorage> storages) {
            super(node, entries);
            this.storages = storages;
        }

        @Override
        public void offers(List<Offer> out) {
            Entry entry = dev.locallogistics.logic.FaceRules.first(entries, Keys.ENERGY);
            if (entry == null) {
                return;
            }
            for (int i = 0; i < storages.size(); i++) {
                IEnergyStorage storage = storages.get(i);
                if (!storage.canExtract()) {
                    continue;
                }
                long amount = Math.min(storage.extractEnergy(Integer.MAX_VALUE, true), budget(entry));
                if (amount > 0) {
                    out.add(new Offer(Keys.ENERGY, amount, i, storage, entry));
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            int wanted = (int) Math.min(Math.min(amount, budget(offer.entry())), Integer.MAX_VALUE);
            if (wanted <= 0) {
                return 0;
            }
            int got = ((IEnergyStorage) offer.handle()).extractEnergy(wanted, simulate);
            if (!simulate) {
                spend(offer.entry(), got);
            }
            return got;
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            ((IEnergyStorage) offer.handle()).receiveEnergy((int) Math.min(amount, Integer.MAX_VALUE), false);
        }

        @Override
        protected long count(Entry entry) {
            return EnergyPorts.count(storages);
        }
    }

    static final class In extends Receiver {
        private final List<IEnergyStorage> storages;

        In(Node node, List<Entry> entries, List<IEnergyStorage> storages) {
            super(node, entries);
            this.storages = storages;
        }

        @Override
        protected long count(Entry entry) {
            return EnergyPorts.count(storages);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            long left = Math.min(amount, Integer.MAX_VALUE);
            long done = 0;
            for (IEnergyStorage storage : storages) {
                if (left <= 0) {
                    break;
                }
                if (!storage.canReceive()) {
                    continue;
                }
                int got = storage.receiveEnergy((int) left, simulate);
                done += got;
                left -= got;
            }
            return done;
        }
    }
}
