package dev.locallogistics.network;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.core.Selector;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.SelectMode;
import dev.locallogistics.logic.Sharing;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import dev.locallogistics.port.ByteBufCodecs;
import dev.locallogistics.port.StreamCodec;
import dev.locallogistics.port.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.function.BiConsumer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Messages between the client and the server. */
public final class ModNetwork {
    /** How far from an icosahedron its screen may still change it. */
    private static final double REACH = 64;

    private ModNetwork() {}

    public record SelectModePayload(SelectMode mode, int distance) implements CustomPacketPayload {
        public static final Type<SelectModePayload> TYPE = new Type<>(LocalLogistics.id("select_mode"));
        public static final StreamCodec<FriendlyByteBuf, SelectModePayload> STREAM_CODEC = StreamCodec.composite(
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
        public static final Type<UnbindPayload> TYPE = new Type<>(LocalLogistics.id("unbind"));
        public static final StreamCodec<FriendlyByteBuf, UnbindPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UnbindPayload::id, UnbindPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Names a bound place on the held icosahedron. */
    public record RenamePayload(int id, String name) implements CustomPacketPayload {
        public static final Type<RenamePayload> TYPE = new Type<>(LocalLogistics.id("rename"));
        public static final StreamCodec<FriendlyByteBuf, RenamePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RenamePayload::id, ByteBufCodecs.stringUtf8(Node.MAX_NAME * 4), RenamePayload::name, RenamePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EditNodePayload(BlockPos hub, Node node) implements CustomPacketPayload {
        public static final Type<EditNodePayload> TYPE = new Type<>(LocalLogistics.id("edit_node"));
        public static final StreamCodec<FriendlyByteBuf, EditNodePayload> STREAM_CODEC = StreamCodec.composite(
                dev.locallogistics.port.Codecs.BLOCK_POS, EditNodePayload::hub,
                Node.STREAM_CODEC, EditNodePayload::node,
                EditNodePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RemoveNodePayload(BlockPos hub, int id) implements CustomPacketPayload {
        public static final Type<RemoveNodePayload> TYPE = new Type<>(LocalLogistics.id("remove_node"));
        public static final StreamCodec<FriendlyByteBuf, RemoveNodePayload> STREAM_CODEC = StreamCodec.composite(
                dev.locallogistics.port.Codecs.BLOCK_POS, RemoveNodePayload::hub,
                ByteBufCodecs.VAR_INT, RemoveNodePayload::id,
                RemoveNodePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EnabledPayload(BlockPos hub, boolean enabled) implements CustomPacketPayload {
        public static final Type<EnabledPayload> TYPE = new Type<>(LocalLogistics.id("enabled"));
        public static final StreamCodec<FriendlyByteBuf, EnabledPayload> STREAM_CODEC = StreamCodec.composite(
                dev.locallogistics.port.Codecs.BLOCK_POS, EnabledPayload::hub,
                dev.locallogistics.port.ByteBufCodecs.BOOL, EnabledPayload::enabled,
                EnabledPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SharingPayload(BlockPos hub, Sharing sharing) implements CustomPacketPayload {
        public static final Type<SharingPayload> TYPE = new Type<>(LocalLogistics.id("sharing"));
        public static final StreamCodec<FriendlyByteBuf, SharingPayload> STREAM_CODEC = StreamCodec.composite(
                dev.locallogistics.port.Codecs.BLOCK_POS, SharingPayload::hub,
                Sharing.STREAM_CODEC, SharingPayload::sharing,
                SharingPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final String VERSION = "2";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(LocalLogistics.id("main"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static int index;

    private static <T extends CustomPacketPayload> void message(Class<T> type, StreamCodec<FriendlyByteBuf, T> codec, NetworkDirection direction,
                                                             BiConsumer<T, NetworkEvent.Context> handler) {
        CHANNEL.messageBuilder(type, index++, direction)
                .encoder((payload, buf) -> codec.encode(buf, payload))
                .decoder(codec::decode)
                .consumerMainThread((payload, context) -> {
                    handler.accept(payload, context.get());
                    context.get().setPacketHandled(true);
                })
                .add();
    }

    public static void register() {
        message(SelectModePayload.class, SelectModePayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                Selector.setMode(context.getSender(), payload.mode(), payload.distance()));
        message(UnbindPayload.class, UnbindPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                Selector.remove(context.getSender(), payload.id()));
        message(RenamePayload.class, RenamePayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                Selector.rename(context.getSender(), payload.id(), payload.name()));
        message(EditNodePayload.class, EditNodePayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.editNode(payload.node())));
        message(RemoveNodePayload.class, RemoveNodePayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.setConfig(hub.config().remove(payload.id()))));
        message(EnabledPayload.class, EnabledPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.setConfig(hub.config().withEnabled(payload.enabled()))));
        message(SharingPayload.class, SharingPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, (payload, context) ->
                withHub(context, payload.hub(), hub -> hub.setConfig(hub.config().withSharing(payload.sharing()))));
        message(FlowsPayload.class, FlowsPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, (payload, context) -> {
            // Only ever handled on the client; the level is looked up there.
            net.minecraft.world.level.Level level = ClientAccess.level();
            if (level != null && level.getBlockEntity(payload.hub()) instanceof IcosahedronBlockEntity hub) {
                hub.setClientFlows(payload.flows());
            }
        });
    }

    private static void withHub(NetworkEvent.Context context, BlockPos pos, Consumer<IcosahedronBlockEntity> action) {
        ServerPlayer player = context.getSender();
        if (player != null && player.level().isLoaded(pos) && player.position().distanceToSqr(Vec3.atCenterOf(pos)) < REACH * REACH
                && player.level().getBlockEntity(pos) instanceof IcosahedronBlockEntity hub) {
            action.accept(hub);
        }
    }

    public static void send(CustomPacketPayload payload) {
        CHANNEL.sendToServer(payload);
    }

    public static void sendToTracking(net.minecraft.world.level.chunk.LevelChunk chunk, CustomPacketPayload payload) {
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), payload);
    }
}
