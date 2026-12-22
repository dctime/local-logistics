package dev.locallogistics.compat;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Keys;
import dev.locallogistics.logic.Node;
import dev.locallogistics.transfer.Network;
import dev.locallogistics.transfer.Offer;
import dev.locallogistics.transfer.Provider;
import dev.locallogistics.transfer.Receiver;
import java.util.List;
import javax.annotation.Nullable;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import dev.locallogistics.port.BlockCapability;

/** Mekanism gases. Only touched when Mekanism is there. */
public final class ChemicalCompat {
    /** On 1.20.1 Mekanism's chemicals that flow through pipes are its gases. */
    public static final BlockCapability<IGasHandler, Direction> CAP = BlockCapability.of(CapabilityManager.get(new CapabilityToken<>() {}));

    private ChemicalCompat() {}

    private static Keys.Chemical key(GasStack stack) {
        return new Keys.Chemical(MekanismAPI.gasRegistry().getKey(stack.getType()), new GasStack(stack, 1));
    }

    private static Action action(boolean simulate) {
        return simulate ? Action.SIMULATE : Action.EXECUTE;
    }

    /** The name of a chemical that JEI handed over, or null if it is something else. */
    @Nullable
    public static ResourceLocation idOf(Object ingredient) {
        return ingredient instanceof GasStack stack && !stack.isEmpty() ? MekanismAPI.gasRegistry().getKey(stack.getType()) : null;
    }

    public static boolean exists(ResourceLocation id) {
        return MekanismAPI.gasRegistry().containsKey(id);
    }

    public static Component name(ResourceLocation id) {
        return java.util.Optional.ofNullable(MekanismAPI.gasRegistry().getValue(id)).map(chemical -> (Component) chemical.getTextComponent()).orElse(Component.literal(id.toString()));
    }

    public static int color(ResourceLocation id) {
        return java.util.Optional.ofNullable(MekanismAPI.gasRegistry().getValue(id)).map(chemical -> chemical.getTint() | 0xFF000000).orElse(0xFF7DFFB0);
    }

    private static long count(List<IGasHandler> handlers, Entry entry) {
        long count = 0;
        for (IGasHandler handler : handlers) {
            for (int tank = 0; tank < handler.getTanks(); tank++) {
                GasStack stack = handler.getChemicalInTank(tank);
                if (!stack.isEmpty() && entry.matcher().test(key(stack))) {
                    count += stack.getAmount();
                }
            }
        }
        return count;
    }

    @Nullable
    public static Provider provider(Network network, Node node, Direction side, List<Entry> entries) {
        List<IGasHandler> handlers = network.handlers(CAP, node, side);
        return handlers.isEmpty() ? null : new Out(node, entries, handlers);
    }

    @Nullable
    public static Receiver receiver(Network network, Node node, Direction side, List<Entry> entries) {
        List<IGasHandler> handlers = network.handlers(CAP, node, side);
        return handlers.isEmpty() ? null : new In(node, entries, handlers);
    }

    private static final class Out extends Provider {
        private final List<IGasHandler> handlers;

        Out(Node node, List<Entry> entries, List<IGasHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        public void offers(List<Offer> out) {
            for (IGasHandler handler : handlers) {
                for (int tank = 0; tank < handler.getTanks(); tank++) {
                    GasStack stack = handler.getChemicalInTank(tank);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    Keys.Chemical key = key(stack);
                    Entry entry = FaceRules.first(entries, key);
                    if (entry == null) {
                        continue;
                    }
                    long amount = Math.min(stack.getAmount(), budget(entry));
                    if (amount > 0) {
                        out.add(new Offer(key, amount, tank, handler, entry));
                    }
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            long wanted = Math.min(amount, budget(offer.entry()));
            if (wanted <= 0) {
                return 0;
            }
            GasStack stack = new GasStack(((GasStack) ((Keys.Chemical) offer.key()).stack()), wanted);
            long got = ((IGasHandler) offer.handle()).extractChemical(stack, action(simulate)).getAmount();
            if (!simulate) {
                spend(offer.entry(), got);
            }
            return got;
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            GasStack stack = new GasStack(((GasStack) ((Keys.Chemical) offer.key()).stack()), amount);
            ((IGasHandler) offer.handle()).insertChemical(stack, Action.EXECUTE);
        }

        @Override
        protected long count(Entry entry) {
            return ChemicalCompat.count(handlers, entry);
        }
    }

    private static final class In extends Receiver {
        private final List<IGasHandler> handlers;

        In(Node node, List<Entry> entries, List<IGasHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        protected long count(Entry entry) {
            return ChemicalCompat.count(handlers, entry);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            GasStack template = (GasStack) ((Keys.Chemical) key).stack();
            long left = amount;
            for (IGasHandler handler : handlers) {
                if (left <= 0) {
                    break;
                }
                GasStack rest = handler.insertChemical(new GasStack(template, left), action(simulate));
                left = rest.isEmpty() ? 0 : rest.getAmount();
            }
            return amount - left;
        }
    }
}
