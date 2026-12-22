package dev.dimlogistics.network;

import dev.dimlogistics.DimensionalLogistics;
import dev.dimlogistics.core.IcosahedronBlockEntity;
import dev.dimlogistics.core.Selector;
import dev.dimlogistics.logic.Node;
import dev.dimlogistics.logic.SelectMode;
import dev.dimlogistics.logic.Sharing;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Messages between the client and the server. */
public final class ModNetwork {
    /** How far from an icosahedron its screen may still change it. */
    private static final double REACH = 64;

    private ModNetwork() {}

    public record SelectModePayload(SelectMode mode, int distance) implements CustomPacketPayload {
        public static final Type<SelectModePayload> TYPE = new Type<>(DimensionalLogistics.id("select_mode"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SelectModePayload> STREAM_CODEC = StreamCodec.composite(
                SelectMode.STREAM_CODEC, SelectModePayload::mode,
                ByteBufCodecs.VAR_INT, SelectModePayload::distance,
                SelectModePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Lets go of a bound place on the held icosahedron; -1 drops the first corner of an area. */
    public record UnbindPayload(int id) implements CustomPacketPayload {
        public static final Type<UnbindPayload> TYPE = new Type<>(DimensionalLogistics.id("unbind"));
        public static final StreamCodec<RegistryFriendlyByteBuf, UnbindPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UnbindPayload::id, UnbindPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Names a bound place on the held icosahedron. */
    public record RenamePayload(int id, String name) implements CustomPacketPayload {
        public static final Type<RenamePayload> TYPE = new Type<>(DimensionalLogistics.id("rename"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RenamePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RenamePayload::id, ByteBufCodecs.stringUtf8(Node.MAX_NAME * 4), RenamePayload::name, RenamePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EditNodePayload(BlockPos hub, Node node) implements CustomPacketPayload {
        public static final Type<EditNodePayload> TYPE = new Type<>(DimensionalLogistics.id("edit_node"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EditNodePayload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, EditNodePayload::hub,
                Node.STREAM_CODEC, EditNodePayload::node,
                EditNodePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RemoveNodePayload(BlockPos hub, int id) implements CustomPacketPayload {
        public static final Type<RemoveNodePayload> TYPE = new Type<>(DimensionalLogistics.id("remove_node"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RemoveNodePayload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RemoveNodePayload::hub,
                ByteBufCodecs.VAR_INT, RemoveNodePayload::id,
                RemoveNodePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EnabledPayload(BlockPos hub, boolean enabled) implements CustomPacketPayload {
        public static final Type<EnabledPayload> TYPE = new Type<>(DimensionalLogistics.id("enabled"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EnabledPayload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, EnabledPayload::hub,
                net.minecraft.network.codec.ByteBufCodecs.BOOL, EnabledPayload::enabled,
                EnabledPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SharingPayload(BlockPos hub, Sharing sharing) implements CustomPacketPayload {
        public static final Type<SharingPayload> TYPE = new Type<>(DimensionalLogistics.id("sharing"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SharingPayload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SharingPayload::hub,
                Sharing.STREAM_CODEC, SharingPayload::sharing,
                SharingPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToServer(SelectModePayload.TYPE, SelectModePayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> Selector.setMode((ServerPlayer) context.player(), payload.mode(), payload.distance())));
        registrar.playToServer(UnbindPayload.TYPE, UnbindPayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> Selector.remove((ServerPlayer) context.player(), payload.id())));
        registrar.playToServer(RenamePayload.TYPE, RenamePayload.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> Selector.rename((ServerPlayer) context.player(), payload.id(), payload.name())));
        registrar.playToServer(EditNodePayload.TYPE, EditNodePayload.STREAM_CODEC, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.editNode(payload.node())));
        registrar.playToServer(RemoveNodePayload.TYPE, RemoveNodePayload.STREAM_CODEC, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.setConfig(hub.config().remove(payload.id()))));
        registrar.playToServer(EnabledPayload.TYPE, EnabledPayload.STREAM_CODEC, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.setConfig(hub.config().withEnabled(payload.enabled()))));
        registrar.playToServer(SharingPayload.TYPE, SharingPayload.STREAM_CODEC, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.setConfig(hub.config().withSharing(payload.sharing()))));
        registrar.playToClient(FlowsPayload.TYPE, FlowsPayload.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player().level().getBlockEntity(payload.hub()) instanceof IcosahedronBlockEntity hub) {
                hub.setClientFlows(payload.flows());
            }
        }));
    }

    private static void withHub(IPayloadContext context, BlockPos pos, Consumer<IcosahedronBlockEntity> action) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            if (player.level().isLoaded(pos) && player.position().distanceToSqr(Vec3.atCenterOf(pos)) < REACH * REACH
                    && player.level().getBlockEntity(pos) instanceof IcosahedronBlockEntity hub) {
                action.accept(hub);
            }
        });
    }

    public static void send(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }
}
