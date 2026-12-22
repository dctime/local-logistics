package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Node;
import java.util.ArrayList;
import java.util.List;

/**
 * Another icosahedron, bound like a container: what goes in is handed to its network,
 * what comes out is taken from the places of its network that send things.
 */
final class LinkPorts {
    private LinkPorts() {}

    private record Via(Provider provider, Offer offer) {}

    static final class Out extends Provider {
        private final List<Provider> others;

        Out(Node node, List<Entry> entries, List<Provider> others) {
            super(node, entries);
            this.others = others;
        }

        @Override
        public void offers(List<Offer> out) {
            List<Offer> theirs = new ArrayList<>();
            for (Provider provider : others) {
                theirs.clear();
                provider.offers(theirs);
                for (Offer offer : theirs) {
                    if (FaceRules.first(entries, offer.key()) != null) {
                        out.add(new Offer(offer.key(), offer.amount(), offer.slot(), new Via(provider, offer), offer.entry()));
                    }
                }
            }
        }

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            Via via = (Via) offer.handle();
            return via.provider().take(via.offer(), amount, simulate);
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            Via via = (Via) offer.handle();
            via.provider().giveBack(via.offer(), amount);
        }
    }

    static final class In extends Receiver {
        private final Network other;
        private final List<Receiver> others;

        In(Node node, List<Entry> entries, Network other, List<Receiver> others) {
            super(node, entries);
            this.other = other;
            this.others = others;
        }

        @Override
        public boolean wants(Object key) {
            if (entry(key) == null) {
                return false;
            }
            for (Receiver receiver : others) {
                if (receiver.wants(key)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public long room(Object key, long amount) {
            return entry(key) == null ? 0 : other.router.room(-1, key, amount, others);
        }

        @Override
        public long put(Object key, long amount, boolean simulate) {
            if (simulate) {
                return room(key, amount);
            }
            if (entry(key) == null) {
                return 0;
            }
            return other.router.deliverHand(new Router.Hand(-1, other.center(), amount), key, amount, others);
        }

        @Override
        protected long count(Entry entry) {
            return 0;
        }

        @Override
        protected long insert(Object key, long amount, Entry entry, boolean simulate) {
            return 0;
        }
    }
}
