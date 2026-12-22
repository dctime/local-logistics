package dev.locallogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What may leave through a face and what is brought to it. */
public record FaceRules(List<Entry> send, List<Entry> receive) {
    public static final int MAX_ENTRIES = 64;
    public static final FaceRules EMPTY = new FaceRules(List.of(), List.of());

    public static final Codec<FaceRules> CODEC = RecordCodecBuilder.create(i -> i.group(
            Entry.CODEC.listOf().optionalFieldOf("send", List.of()).forGetter(FaceRules::send),
            Entry.CODEC.listOf().optionalFieldOf("receive", List.of()).forGetter(FaceRules::receive)
    ).apply(i, FaceRules::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, FaceRules> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)), FaceRules::send,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)), FaceRules::receive,
            FaceRules::new);

    public FaceRules {
        send = List.copyOf(send.size() > MAX_ENTRIES ? send.subList(0, MAX_ENTRIES) : send);
        receive = List.copyOf(receive.size() > MAX_ENTRIES ? receive.subList(0, MAX_ENTRIES) : receive);
    }

    public boolean isEmpty() {
        return send.isEmpty() && receive.isEmpty();
    }

    public List<Entry> list(boolean sending) {
        return sending ? send : receive;
    }

    public FaceRules with(boolean sending, List<Entry> entries) {
        return sending ? new FaceRules(entries, receive) : new FaceRules(send, entries);
    }

    public boolean sends(Resource resource) {
        return send.stream().anyMatch(entry -> entry.matcher().resource() == resource);
    }

    public boolean receives(Resource resource) {
        return receive.stream().anyMatch(entry -> entry.matcher().resource() == resource);
    }

    /** The first entry that is about this key; the order of the list decides. */
    @Nullable
    public static Entry first(List<Entry> entries, Object key) {
        for (Entry entry : entries) {
            if (entry.matcher().test(key)) {
                return entry;
            }
        }
        return null;
    }
}
