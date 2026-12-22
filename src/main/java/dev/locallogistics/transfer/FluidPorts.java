package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Node;
import java.util.List;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Faces of tanks. */
final class FluidPorts {
    private FluidPorts() {}

    private static IFluidHandler.FluidAction action(boolean simulate) {
        return simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE;
    }

    private static long count(List<IFluidHandler> handlers, Entry entry) {
        long count = 0;
        for (IFluidHandler handler : handlers) {
            for (int tank = 0; tank < handler.getTanks(); tank++) {
                FluidStack fluid = handler.getFluidInTank(tank);
                if (!fluid.isEmpty() && entry.matcher().test(fluid)) {
                    count += fluid.getAmount();
                }
            }
        }
        return count;
    }

    static final class Out extends Provider {
        private final List<IFluidHandler> handlers;

        Out(Node node, List<Entry> entries, List<IFluidHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        public void offers(List<Offer> out) {
            for (IFluidHandler handler : handlers) {
                for (int tank = 0; tank < handler.getTanks(); tank++) {
                    FluidStack fluid = handler.getFluidInTank(tank);
                    if (fluid.isEmpty()) {
                        continue;
                    }
                    Entry entry = dev.locallogistics.logic.FaceRules.first(entries, fluid);
                    if (entry == null) {
                        continue;
                    }
                    long amount = Math.min(fluid.getAmount(), budget(entry));
                    if (amount > 0) {
                        out.add(new Offer(fluid.copyWithAmount(1), amount, tank, handler, entry));
                    }
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            IFluidHandler handler = (IFluidHandler) offer.handle();
            int wanted = (int) Math.min(Math.min(amount, budget(offer.entry())), Integer.MAX_VALUE);
            if (wanted <= 0) {
                return 0;
            }
            FluidStack got = handler.drain(((FluidStack) offer.key()).copyWithAmount(wanted), action(simulate));
            if (!simulate) {
                spend(offer.entry(), got.getAmount());
            }
            return got.getAmount();
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            ((IFluidHandler) offer.handle()).fill(((FluidStack) offer.key()).copyWithAmount((int) amount), IFluidHandler.FluidAction.EXECUTE);
        }

        @Override
        protected long count(Entry entry) {
            return FluidPorts.count(handlers, entry);
        }
    }

    static final class In extends Receiver {
        private final List<IFluidHandler> handlers;

        In(Node node, List<Entry> entries, List<IFluidHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        protected long count(Entry entry) {
            return FluidPorts.count(handlers, entry);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            long left = Math.min(amount, Integer.MAX_VALUE);
            long done = 0;
            for (IFluidHandler handler : handlers) {
                if (left <= 0) {
                    break;
                }
                int filled = handler.fill(((FluidStack) key).copyWithAmount((int) left), action(simulate));
                done += filled;
                left -= filled;
            }
            return done;
        }
    }
}
