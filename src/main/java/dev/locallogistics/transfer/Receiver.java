package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Node;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;

/** A face that takes things in, following its receive list: each entry fills up to its amount. */
public abstract class Receiver {
    final int node;
    final Vec3 center;
    protected final List<Entry> entries;
    private final Map<Entry, long[]> filled = new HashMap<>();

    protected Receiver(Node node, List<Entry> entries) {
        this(node.id(), node.selection().center(), entries);
    }

    protected Receiver(int node, Vec3 center, List<Entry> entries) {
        this.node = node;
        this.center = center;
        this.entries = entries;
    }

    @Nullable
    protected Entry entry(Object key) {
        return FaceRules.first(entries, key);
    }

    public boolean wants(Object key) {
        return entry(key) != null;
    }

    /** How much of amount would be taken now. */
    public long room(Object key, long amount) {
        return put(key, amount, true);
    }

    /** Takes in up to amount and says how much that was. */
    public long put(Object key, long amount, boolean simulate) {
        Entry entry = entry(key);
        if (entry == null) {
            return 0;
        }
        long limit = Math.min(amount, limit(entry));
        if (limit <= 0) {
            return 0;
        }
        long done = insert(key, limit, entry, simulate);
        if (!simulate && done > 0 && !entry.unlimited() && !freshCount()) {
            filled.get(entry)[0] += done;
        }
        return done;
    }

    private long limit(Entry entry) {
        if (entry.unlimited()) {
            return Long.MAX_VALUE;
        }
        if (freshCount()) {
            // Read again each time: other faces of the same block may have filled it meanwhile.
            return entry.amount() - count(entry);
        }
        return entry.amount() - filled.computeIfAbsent(entry, e -> new long[]{count(e)})[0];
    }

    /** False where counting is costly, such as for blocks in a large area; then the count is taken once per tick. */
    protected boolean freshCount() {
        return true;
    }

    /** How much of what the entry is about is there already. */
    protected abstract long count(Entry entry);

    protected abstract long insert(Object key, long amount, Entry entry, boolean simulate);
}
