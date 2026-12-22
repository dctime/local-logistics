package dev.locallogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One line on a list of a face. On a send list the amount is what stays behind; on a receive list it is what the
 * place is filled up to. Slots, when there are any, are the only ones used; only items have slots.
 */
public record Entry(Matcher matcher, long amount, List<Integer> slots) {
    public static final long UNLIMITED = Long.MAX_VALUE;
    public static final int MAX_SLOT = 4095;

    public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Matcher.CODEC.fieldOf("matcher").forGetter(Entry::matcher),
            Codec.LONG.optionalFieldOf("amount", UNLIMITED).forGetter(Entry::amount),
            Codec.intRange(0, MAX_SLOT).listOf().optionalFieldOf("slots", List.of()).forGetter(Entry::slots)
    ).apply(i, Entry::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
            Matcher.STREAM_CODEC, Entry::matcher,
            ByteBufCodecs.VAR_LONG, Entry::amount,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(256)), Entry::slots,
            Entry::new);

    public Entry {
        amount = Math.max(0, amount);
        slots = List.copyOf(slots.stream().filter(slot -> slot >= 0 && slot <= MAX_SLOT).distinct().sorted().toList());
    }

    /** What a new entry starts with: send everything, or take without limit. */
    public static Entry of(Matcher matcher, boolean send) {
        return new Entry(matcher, send ? 0 : UNLIMITED, List.of());
    }

    public boolean allows(int slot) {
        return slots.isEmpty() || java.util.Collections.binarySearch(slots, slot) >= 0;
    }

    public boolean unlimited() {
        return amount == UNLIMITED;
    }

    public Entry withAmount(long amount) {
        return new Entry(matcher, amount, slots);
    }

    public Entry withMatcher(Matcher matcher) {
        return new Entry(matcher, amount, slots);
    }

    public Entry withSlots(List<Integer> slots) {
        return new Entry(matcher, amount, slots);
    }

    /** Slots written as 0-3,7. */
    public static String formatSlots(List<Integer> slots) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < slots.size(); i++) {
            int start = slots.get(i);
            int end = start;
            while (i + 1 < slots.size() && slots.get(i + 1) == end + 1) {
                end = slots.get(++i);
            }
            if (!text.isEmpty()) {
                text.append(',');
            }
            text.append(start == end ? String.valueOf(start) : start + "-" + end);
        }
        return text.toString();
    }

    /** Reads what formatSlots writes; anything that does not make sense is left out. */
    public static List<Integer> parseSlots(String text) {
        List<Integer> slots = new ArrayList<>();
        for (String part : text.split("[,\\s]+")) {
            if (part.isEmpty()) {
                continue;
            }
            try {
                int dash = part.indexOf('-', 1);
                int start = Integer.parseInt(dash < 0 ? part : part.substring(0, dash));
                int end = dash < 0 ? start : Integer.parseInt(part.substring(dash + 1));
                for (int slot = Math.max(0, Math.min(start, end)); slot <= Math.min(MAX_SLOT, Math.max(start, end)) && slots.size() < 256; slot++) {
                    slots.add(slot);
                }
            } catch (NumberFormatException ignored) {
                // left out
            }
        }
        return slots;
    }
}
