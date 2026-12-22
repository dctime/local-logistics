package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Node;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/** A face that gives things away, following its send list. */
public abstract class Provider {
    final int node;
    final Vec3 center;
    protected final List<Entry> entries;
    /** How much each entry may still give this tick, when it keeps something back. */
    private final Map<Entry, long[]> budgets = new HashMap<>();

    protected Provider(Node node, List<Entry> entries) {
        this(node.id(), node.selection().center(), entries);
    }

    protected Provider(int node, Vec3 center, List<Entry> entries) {
        this.node = node;
        this.center = center;
        this.entries = entries;
    }

    /** Everything that could leave right now. */
    public abstract void offers(List<Offer> out);

    /** Takes up to amount of the offer and says how much that was. */
    public abstract long take(Offer offer, long amount, boolean simulate);

    /** Takes back what was taken but found no place after all. */
    public void giveBack(Offer offer, long amount) {}

    /** How much of what the entry is about is there, for keeping some back. */
    protected long count(Entry entry) {
        return 0;
    }

    protected long budget(Entry entry) {
        if (entry == null || entry.amount() == 0) {
            return Long.MAX_VALUE;
        }
        if (entry.unlimited()) {
            return 0;
        }
        if (freshCount()) {
            // Read again each time: other faces of the same block may have taken from it meanwhile.
            return Math.max(0, count(entry) - entry.amount());
        }
        return budgets.computeIfAbsent(entry, e -> new long[]{count(e) - e.amount()})[0];
    }

    /** False where counting is costly, such as for blocks in a large area; then the count is taken once per tick. */
    protected boolean freshCount() {
        return true;
    }

    protected void spend(Entry entry, long amount) {
        if (entry != null && entry.amount() != 0 && !entry.unlimited() && !freshCount()) {
            budget(entry);
            budgets.get(entry)[0] -= amount;
        }
    }
}
