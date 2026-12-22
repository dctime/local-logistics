package dev.locallogistics.network;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.transfer.Flow;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import dev.locallogistics.port.ByteBufCodecs;
import dev.locallogistics.port.StreamCodec;
import dev.locallogistics.port.CustomPacketPayload;

/** What flowed through a network during the last seconds, for players nearby. */
public record FlowsPayload(BlockPos hub, List<Flow> flows) implements CustomPacketPayload {
    public static final Type<FlowsPayload> TYPE = new Type<>(LocalLogistics.id("flows"));
    public static final StreamCodec<FriendlyByteBuf, FlowsPayload> STREAM_CODEC = StreamCodec.composite(
            dev.locallogistics.port.Codecs.BLOCK_POS, FlowsPayload::hub,
            Flow.STREAM_CODEC.apply(ByteBufCodecs.list(4096)), FlowsPayload::flows,
            FlowsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
