package dev.locallogistics.transfer;

import dev.locallogistics.logic.Entry;
import javax.annotation.Nullable;

/** Something a provider could give: what, how much at most, and where it is. */
public record Offer(Object key, long amount, int slot, @Nullable Object handle, @Nullable Entry entry) {}
