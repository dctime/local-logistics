package dev.locallogistics.compat;

import com.hollingsworth.arsnouveau.api.source.ISourceTile;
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
import net.minecraft.core.Direction;
import dev.locallogistics.port.BlockCapability;

/** Source of Ars Nouveau. Only touched when Ars Nouveau is there. */
public final class SourceCompat {
    /** On 1.20.1 the jars and the like hold source themselves, from every side. */
    public static final BlockCapability<SourceJar, Direction> CAP =
            BlockCapability.direct((entity, side) -> entity instanceof ISourceTile tile ? new SourceJar(tile) : null);

    private SourceCompat() {}

    private static long count(List<SourceJar> jars) {
        long count = 0;
        for (SourceJar jar : jars) {
            count += jar.getSource();
        }
        return count;
    }

    @Nullable
    public static Provider provider(Network network, Node node, Direction side, List<Entry> entries) {
        List<SourceJar> jars = network.handlers(CAP, node, side);
        return jars.isEmpty() ? null : new Out(node, entries, jars);
    }

    @Nullable
    public static Receiver receiver(Network network, Node node, Direction side, List<Entry> entries) {
        List<SourceJar> jars = network.handlers(CAP, node, side);
        return jars.isEmpty() ? null : new In(node, entries, jars);
    }

    private static final class Out extends Provider {
        private final List<SourceJar> jars;

        Out(Node node, List<Entry> entries, List<SourceJar> jars) {
            super(node, entries);
            this.jars = jars;
        }

        @Override
        public void offers(List<Offer> out) {
            Entry entry = FaceRules.first(entries, Keys.SOURCE);
            if (entry == null) {
                return;
            }
            for (int i = 0; i < jars.size(); i++) {
                SourceJar jar = jars.get(i);
                if (!jar.canExtract()) {
                    continue;
                }
                long amount = Math.min(jar.extractSource(Integer.MAX_VALUE, true), budget(entry));
                if (amount > 0) {
                    out.add(new Offer(Keys.SOURCE, amount, i, jar, entry));
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            int wanted = (int) Math.min(Math.min(amount, budget(offer.entry())), Integer.MAX_VALUE);
            if (wanted <= 0) {
                return 0;
            }
            int got = ((SourceJar) offer.handle()).extractSource(wanted, simulate);
            if (!simulate) {
                spend(offer.entry(), got);
            }
            return got;
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            ((SourceJar) offer.handle()).receiveSource((int) Math.min(amount, Integer.MAX_VALUE), false);
        }

        @Override
        protected long count(Entry entry) {
            return SourceCompat.count(jars);
        }
    }

    private static final class In extends Receiver {
        private final List<SourceJar> jars;

        In(Node node, List<Entry> entries, List<SourceJar> jars) {
            super(node, entries);
            this.jars = jars;
        }

        @Override
        protected long count(Entry entry) {
            return SourceCompat.count(jars);
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            long left = Math.min(amount, Integer.MAX_VALUE);
            long done = 0;
            for (SourceJar jar : jars) {
                if (left <= 0) {
                    break;
                }
                if (!jar.canReceive()) {
                    continue;
                }
                int got = jar.receiveSource((int) left, simulate);
                done += got;
                left -= got;
            }
            return done;
        }
    }
}
