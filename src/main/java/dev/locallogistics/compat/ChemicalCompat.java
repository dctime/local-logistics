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
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;

/** Mekanism chemicals. Only touched when Mekanism is there. */
public final class ChemicalCompat {
    public static final BlockCapability<IChemicalHandler, Direction> CAP =
            BlockCapability.createSided(ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class);

    private ChemicalCompat() {}

    private static Keys.Chemical key(ChemicalStack stack) {
        return new Keys.Chemical(MekanismAPI.CHEMICAL_REGISTRY.getKey(stack.getChemical()), stack.copyWithAmount(1));
    }

    private static Action action(boolean simulate) {
        return simulate ? Action.SIMULATE : Action.EXECUTE;
    }

    /** The name of a chemical that JEI handed over, or null if it is something else. */
    @Nullable
    public static ResourceLocation idOf(Object ingredient) {
        return ingredient instanceof ChemicalStack stack && !stack.isEmpty() ? MekanismAPI.CHEMICAL_REGISTRY.getKey(stack.getChemical()) : null;
    }

    public static boolean exists(ResourceLocation id) {
        return MekanismAPI.CHEMICAL_REGISTRY.containsKey(id);
    }

    public static Component name(ResourceLocation id) {
        return MekanismAPI.CHEMICAL_REGISTRY.getOptional(id).map(chemical -> (Component) chemical.getTextComponent()).orElse(Component.literal(id.toString()));
    }

    public static int color(ResourceLocation id) {
        return MekanismAPI.CHEMICAL_REGISTRY.getOptional(id).map(chemical -> chemical.getTint() | 0xFF000000).orElse(0xFF7DFFB0);
    }

    private static long count(List<IChemicalHandler> handlers, Entry entry) {
        long count = 0;
        for (IChemicalHandler handler : handlers) {
            for (int tank = 0; tank < handler.getChemicalTanks(); tank++) {
                ChemicalStack stack = handler.getChemicalInTank(tank);
                if (!stack.isEmpty() && entry.matcher().test(key(stack))) {
                    count += stack.getAmount();
                }
            }
        }
        return count;
    }

    @Nullable
    public static Provider provider(Network network, Node node, Direction side, List<Entry> entries) {
        List<IChemicalHandler> handlers = network.handlers(CAP, node, side);
        return handlers.isEmpty() ? null : new Out(node, entries, handlers);
    }

    @Nullable
    public static Receiver receiver(Network network, Node node, Direction side, List<Entry> entries) {
        List<IChemicalHandler> handlers = network.handlers(CAP, node, side);
        return handlers.isEmpty() ? null : new In(node, entries, handlers);
    }

    private static final class Out extends Provider {
        private final List<IChemicalHandler> handlers;

        Out(Node node, List<Entry> entries, List<IChemicalHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        public void offers(List<Offer> out) {
            for (IChemicalHandler handler : handlers) {
                for (int tank = 0; tank < handler.getChemicalTanks(); tank++) {
                    ChemicalStack stack = handler.getChemicalInTank(tank);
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
            ChemicalStack stack = ((ChemicalStack) ((Keys.Chemical) offer.key()).stack()).copyWithAmount(wanted);
            long got = ((IChemicalHandler) offer.handle()).extractChemical(stack, action(simulate)).getAmount();
            if (!simulate) {
                spend(offer.entry(), got);
            }
            return got;
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            ChemicalStack stack = ((ChemicalStack) ((Keys.Chemical) offer.key()).stack()).copyWithAmount(amount);
            ((IChemicalHandler) offer.handle()).insertChemical(stack, Action.EXECUTE);
        }

        @Override
        protected long count(Entry entry) {
            return ChemicalCompat.count(handlers, entry);
        }
    }

    private static final class In extends Receiver {
        private final List<IChemicalHandler> handlers;

        In(Node node, List<Entry> entries, List<IChemicalHandler> handlers) {
            super(node, entries);
            this.handlers = handlers;
        }

        @Override
        protected long count(Entry entry) {
            return ChemicalCompat.count(handlers, entry);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            ChemicalStack template = (ChemicalStack) ((Keys.Chemical) key).stack();
            long left = amount;
            for (IChemicalHandler handler : handlers) {
                if (left <= 0) {
                    break;
                }
                ChemicalStack rest = handler.insertChemical(template.copyWithAmount(left), action(simulate));
                left = rest.isEmpty() ? 0 : rest.getAmount();
            }
            return amount - left;
        }
    }
}
