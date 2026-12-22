package dev.locallogistics.transfer;

import dev.locallogistics.logic.Keys;
import dev.locallogistics.logic.Sharing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Moves things from providers to receivers of one network, shared out the way the network is set to. */
public final class Router {
    private final Network network;
    /** Whose turn it is to get the first share, for each kind of thing. */
    private final Map<String, Integer> turns = new HashMap<>();

    Router(Network network) {
        this.network = network;
    }

    /** Moves everything that can go right now. Says whether anything moved. */
    boolean run(List<Provider> providers, List<Receiver> receivers) {
        boolean moved = false;
        List<Offer> offers = new ArrayList<>();
        for (Provider provider : providers) {
            if (provider instanceof WorldPorts.Breaker breaker) {
                moved |= breaker.breakBlocks(this, receivers);
                continue;
            }
            offers.clear();
            provider.offers(offers);
            for (Offer offer : offers) {
                moved |= deliver(provider, offer, offer.amount(), receivers) > 0;
            }
        }
        return moved;
    }

    /** How much of amount the receivers could take, apart from those of the giving place itself. */
    long room(int from, Object key, long amount, List<Receiver> receivers) {
        long room = 0;
        for (Receiver receiver : receivers) {
            if (receiver.node != from && receiver.wants(key)) {
                room += receiver.room(key, amount - room);
                if (room >= amount) {
                    return amount;
                }
            }
        }
        return room;
    }

    /** Hands out things that are already taken out of wherever they were. */
    long deliverHand(Hand hand, Object key, long amount, List<Receiver> receivers) {
        return deliver(hand, new Offer(key, amount, 0, null, null), amount, receivers);
    }

    long deliver(Provider provider, Offer offer, long amount, List<Receiver> receivers) {
        Object key = offer.key();
        List<Receiver> candidates = new ArrayList<>();
        for (Receiver receiver : receivers) {
            if (receiver.node != provider.node && receiver.wants(key)) {
                candidates.add(receiver);
            }
        }
        int n = candidates.size();
        if (n == 0 || amount <= 0) {
            return 0;
        }
        long[] room = new long[n];
        long total = 0;
        for (int i = 0; i < n; i++) {
            room[i] = Math.max(0, candidates.get(i).room(key, amount));
            total += room[i];
        }
        if (total <= 0) {
            return 0;
        }
        String id = Keys.id(key);
        int turn = Math.floorMod(turns.getOrDefault(id, 0), n);
        Sharing sharing = network.config().sharing();
        long[] shares = switch (sharing) {
            case NEAREST -> Split.byRank(room, ranks(provider, candidates), turn, amount);
            case EVEN -> Split.even(room, turn, amount);
            case STRICT -> Split.even(room, turn, Split.strictTotal(room, turn, amount));
        };
        long moved = 0;
        for (int i = 0; i < n; i++) {
            if (shares[i] > 0) {
                moved += move(provider, offer, candidates.get(i), shares[i]);
            }
        }
        if (moved > 0) {
            turns.put(id, (int) ((turn + moved) % n));
        }
        return moved;
    }

    private static long[] ranks(Provider provider, List<Receiver> candidates) {
        long[] ranks = new long[candidates.size()];
        for (int i = 0; i < ranks.length; i++) {
            ranks[i] = Math.round(candidates.get(i).center.distanceToSqr(provider.center) * 16);
        }
        return ranks;
    }

    private long move(Provider provider, Offer offer, Receiver receiver, long amount) {
        long can = provider.take(offer, amount, true);
        if (can <= 0) {
            return 0;
        }
        long accepted = receiver.put(offer.key(), can, true);
        if (accepted <= 0) {
            return 0;
        }
        long taken = provider.take(offer, accepted, false);
        if (taken <= 0) {
            return 0;
        }
        long put = receiver.put(offer.key(), taken, false);
        if (put < taken) {
            provider.giveBack(offer, taken - put);
        }
        if (put > 0) {
            network.flows.add(provider.node, receiver.node, offer.key(), put);
        }
        return put;
    }

    /** Things in hand, such as what a broken block dropped or what came from another network. */
    static final class Hand extends Provider {
        private long left;

        Hand(int node, net.minecraft.world.phys.Vec3 center, long amount) {
            super(node, center, List.of());
            left = amount;
        }

        @Override
        public void offers(List<Offer> out) {}

        @Override
        public long take(Offer offer, long amount, boolean simulate) {
            long taken = Math.min(amount, left);
            if (!simulate) {
                left -= taken;
            }
            return taken;
        }

        @Override
        public void giveBack(Offer offer, long amount) {
            left += amount;
        }
    }
}
