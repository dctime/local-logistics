package dev.locallogistics.port;

import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import net.minecraft.network.FriendlyByteBuf;

/** The basic codecs of Minecraft 1.20.5 and later, for StreamCodec on 1.20.1. */
public final class ByteBufCodecs {
    private ByteBufCodecs() {}

    private static FriendlyByteBuf wrap(ByteBuf buf) {
        return buf instanceof FriendlyByteBuf friendly ? friendly : new FriendlyByteBuf(buf);
    }

    public static final StreamCodec<ByteBuf, Integer> VAR_INT = StreamCodec.of((buf, v) -> wrap(buf).writeVarInt(v), buf -> wrap(buf).readVarInt());
    public static final StreamCodec<ByteBuf, Long> VAR_LONG = StreamCodec.of((buf, v) -> wrap(buf).writeVarLong(v), buf -> wrap(buf).readVarLong());
    public static final StreamCodec<ByteBuf, Integer> INT = StreamCodec.of(ByteBuf::writeInt, ByteBuf::readInt);
    public static final StreamCodec<ByteBuf, Boolean> BOOL = StreamCodec.of(ByteBuf::writeBoolean, ByteBuf::readBoolean);
    public static final StreamCodec<ByteBuf, Float> FLOAT = StreamCodec.of(ByteBuf::writeFloat, ByteBuf::readFloat);
    public static final StreamCodec<ByteBuf, Double> DOUBLE = StreamCodec.of(ByteBuf::writeDouble, ByteBuf::readDouble);
    public static final StreamCodec<ByteBuf, String> STRING_UTF8 = stringUtf8(32767);

    public static StreamCodec<ByteBuf, String> stringUtf8(int max) {
        return StreamCodec.of((buf, v) -> wrap(buf).writeUtf(v, max), buf -> wrap(buf).readUtf(max));
    }

    public static <T> StreamCodec<ByteBuf, T> idMapper(IntFunction<T> byId, ToIntFunction<T> toId) {
        return StreamCodec.of((buf, v) -> wrap(buf).writeVarInt(toId.applyAsInt(v)), buf -> byId.apply(wrap(buf).readVarInt()));
    }

    public static <B extends ByteBuf, V> Function<StreamCodec<B, V>, StreamCodec<B, List<V>>> list(int max) {
        return codec -> StreamCodec.of((buf, list) -> {
            if (list.size() > max) {
                throw new IllegalArgumentException("List too long: " + list.size() + " > " + max);
            }
            wrap(buf).writeVarInt(list.size());
            for (V v : list) {
                codec.encode(buf, v);
            }
        }, buf -> {
            int size = wrap(buf).readVarInt();
            if (size > max) {
                throw new IllegalArgumentException("List too long: " + size + " > " + max);
            }
            List<V> list = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                list.add(codec.decode(buf));
            }
            return list;
        });
    }

    public static <B extends ByteBuf, K, V, M extends Map<K, V>> StreamCodec<B, M> map(IntFunction<? extends M> factory,
                                                                                     StreamCodec<? super B, K> keys,
                                                                                     StreamCodec<? super B, V> values, int max) {
        return StreamCodec.of((buf, map) -> {
            wrap(buf).writeVarInt(map.size());
            map.forEach((k, v) -> {
                keys.encode(buf, k);
                values.encode(buf, v);
            });
        }, buf -> {
            int size = wrap(buf).readVarInt();
            if (size > max) {
                throw new IllegalArgumentException("Map too big: " + size + " > " + max);
            }
            M map = factory.apply(Math.min(size, 65536));
            for (int i = 0; i < size; i++) {
                K k = keys.decode(buf);
                V v = values.decode(buf);
                map.put(k, v);
            }
            return map;
        });
    }

    public static <B extends ByteBuf, K, V, M extends Map<K, V>> StreamCodec<B, M> map(IntFunction<? extends M> factory,
                                                                                     StreamCodec<? super B, K> keys,
                                                                                     StreamCodec<? super B, V> values) {
        return map(factory, keys, values, Integer.MAX_VALUE);
    }

    static String utf8(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
