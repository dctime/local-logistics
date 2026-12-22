package dev.locallogistics.transfer;

import dev.locallogistics.logic.Resource;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * How much of one thing went from one bound place to another, on average per second over the last minute.
 * From is -1 for things that came from another network. Active: something moved in the last two seconds.
 */
public record Flow(int from, int to, Resource resource, ItemStack icon, String id, float perSecond, boolean active) {
    public static final StreamCodec<ByteBuf, Resource> RESOURCE_CODEC = ByteBufCodecs.idMapper(i -> Resource.values()[Math.floorMod(i, Resource.values().length)], Resource::ordinal);

    public static final StreamCodec<RegistryFriendlyByteBuf, Flow> STREAM_CODEC = StreamCodec.of((buf, flow) -> {
        ByteBufCodecs.VAR_INT.encode(buf, flow.from());
        ByteBufCodecs.VAR_INT.encode(buf, flow.to());
        RESOURCE_CODEC.encode(buf, flow.resource());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, flow.icon());
        ByteBufCodecs.STRING_UTF8.encode(buf, flow.id());
        buf.writeFloat(flow.perSecond());
        buf.writeBoolean(flow.active());
    }, buf -> new Flow(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), RESOURCE_CODEC.decode(buf),
            ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), buf.readFloat(), buf.readBoolean()));

    /** As much as items, for the width of lines. */
    public double weight() {
        return perSecond / resource.scale;
    }

    public boolean sameRoute(Flow other) {
        return other != null && from == other.from && to == other.to && id.equals(other.id);
    }

    public boolean touches(int node) {
        return from == node || to == node;
    }
}
