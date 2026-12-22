package dev.dimlogistics.core;

import dev.dimlogistics.DimensionalLogistics;
import dev.dimlogistics.logic.NetworkConfig;
import dev.dimlogistics.logic.Node;
import dev.dimlogistics.network.FlowsPayload;
import dev.dimlogistics.transfer.Flow;
import dev.dimlogistics.transfer.Network;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/** Holds the settings of a placed icosahedron and, on the server, the network that does the moving. */
public class IcosahedronBlockEntity extends BlockEntity {
    private NetworkConfig config = NetworkConfig.EMPTY;
    @Nullable
    private Network network;
    /** On the client: what flowed during the last seconds, for the lines and the screen. */
    private List<Flow> clientFlows = List.of();

    public IcosahedronBlockEntity(BlockPos pos, BlockState state) {
        super(DimensionalLogistics.ICOSAHEDRON_ENTITY.get(), pos, state);
    }

    public NetworkConfig config() {
        return config;
    }

    /** Only on the server. */
    public Network network() {
        if (network == null) {
            network = new Network(this);
        }
        return network;
    }

    public void setConfig(NetworkConfig config) {
        this.config = config;
        setChanged();
        if (network != null) {
            network.invalidate();
        }
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void editNode(Node node) {
        if (config.node(node.id()) != null) {
            setConfig(config.edit(node));
        }
    }

    public static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, IcosahedronBlockEntity hub) {
        hub.network().tick();
    }

    public void sendFlows(List<Flow> flows) {
        if (level instanceof ServerLevel server) {
            PacketDistributor.sendToPlayersTrackingChunk(server, new ChunkPos(worldPosition), new FlowsPayload(worldPosition, flows));
        }
    }

    public List<Flow> clientFlows() {
        return clientFlows;
    }

    public void setClientFlows(List<Flow> flows) {
        clientFlows = List.copyOf(flows);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        NetworkConfig.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), config)
                .ifSuccess(encoded -> tag.put("network", encoded));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        config = tag.contains("network")
                ? NetworkConfig.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("network")).result().orElse(NetworkConfig.EMPTY)
                : NetworkConfig.EMPTY;
        if (network != null) {
            network.invalidate();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        config = input.getOrDefault(DimensionalLogistics.NETWORK.get(), NetworkConfig.EMPTY);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(DimensionalLogistics.NETWORK.get(), config);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("network");
    }
}
