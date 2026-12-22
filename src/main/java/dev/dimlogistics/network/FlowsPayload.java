package dev.dimlogistics.network;

import dev.dimlogistics.DimensionalLogistics;
import dev.dimlogistics.transfer.Flow;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What flowed through a network during the last seconds, for players nearby. */
public record FlowsPayload(BlockPos hub, List<Flow> flows) implements CustomPacketPayload {
    public static final Type<FlowsPayload> TYPE = new Type<>(DimensionalLogistics.id("flows"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlowsPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, FlowsPayload::hub,
            Flow.STREAM_CODEC.apply(ByteBufCodecs.list(4096)), FlowsPayload::flows,
            FlowsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
