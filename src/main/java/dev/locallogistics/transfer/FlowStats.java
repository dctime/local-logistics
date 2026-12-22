package dev.locallogistics.transfer;

import dev.locallogistics.logic.Keys;
import dev.locallogistics.logic.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;

/** Adds up what moves, and once a second turns the last minute of it into an average per second. */
public final class FlowStats {
    private static final class Sum {
        final int from;
        final int to;
        final Resource resource;
        final ItemStack icon;
        final String id;
        final long[] seconds = new long[WINDOW];
        long amount;
        long total;
        int at;
        int filled;
        int quiet;

        Sum(int from, int to, Object key) {
            this.from = from;
            this.to = to;
            resource = Keys.resource(key);
            icon = key instanceof ItemStack stack ? stack.copyWithCount(1)
                    : key instanceof FluidStack fluid && fluid.getFluid().getBucket() != Items.AIR ? new ItemStack(fluid.getFluid().getBucket()) : ItemStack.EMPTY;
            id = Keys.baseId(key);
        }
    }

    private static final int WINDOW = 60;
    private final Map<String, Sum> sums = new HashMap<>();
    private List<Flow> snapshot = List.of();
    private int ticks;
    private boolean fresh;

    public void add(int from, int to, Object key, long amount) {
        sums.computeIfAbsent(from + ">" + to + ">" + Keys.id(key), k -> {
            // A route that just started shows at once instead of at the next full second.
            fresh = true;
            return new Sum(from, to, key);
        }).amount += amount;
    }

    /** Says whether there is a new picture to show players. */
    public boolean tick() {
        if (++ticks < 20 && !fresh) {
            return false;
        }
        // Rates are per second; a first look after part of a second still counts what moved as one second's worth.
        ticks = 0;
        fresh = false;
        List<Flow> flows = new ArrayList<>();
        for (Iterator<Sum> it = sums.values().iterator(); it.hasNext(); ) {
            Sum sum = it.next();
            // The average over the last minute, or over as long as the route has been running if that is less.
            sum.total += sum.amount - sum.seconds[sum.at];
            sum.seconds[sum.at] = sum.amount;
            sum.at = (sum.at + 1) % WINDOW;
            sum.filled = Math.min(sum.filled + 1, WINDOW);
            sum.quiet = sum.amount == 0 ? sum.quiet + 1 : 0;
            sum.amount = 0;
            if (sum.total <= 0) {
                it.remove();
            } else {
                flows.add(new Flow(sum.from, sum.to, sum.resource, sum.icon, sum.id, sum.total / (float) sum.filled, sum.quiet < 2));
            }
        }
        boolean changed = !flows.isEmpty() || !snapshot.isEmpty();
        snapshot = List.copyOf(flows);
        return changed;
    }

    public List<Flow> snapshot() {
        return snapshot;
    }
}
