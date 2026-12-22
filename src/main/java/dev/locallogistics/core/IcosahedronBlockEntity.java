package dev.locallogistics.core;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.network.FlowsPayload;
import dev.locallogistics.transfer.Flow;
import dev.locallogistics.transfer.Network;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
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

/** Holds the settings of a placed icosahedron and, on the server, the network that does the moving. */
public class IcosahedronBlockEntity extends BlockEntity {
    private NetworkConfig config = NetworkConfig.EMPTY;
    @Nullable
    private Network network;
    /** On the client: what flowed during the last seconds, for the lines and the screen. */
    private List<Flow> clientFlows = List.of();

    public IcosahedronBlockEntity(BlockPos pos, BlockState state) {
        super(LocalLogistics.ICOSAHEDRON_ENTITY.get(), pos, state);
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
            dev.locallogistics.network.ModNetwork.sendToTracking(server.getChunkAt(worldPosition), new FlowsPayload(worldPosition, flows));
        }
    }

    public List<Flow> clientFlows() {
        return clientFlows;
    }

    public void setClientFlows(List<Flow> flows) {
        clientFlows = List.copyOf(flows);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        NetworkConfig.CODEC.encodeStart(NbtOps.INSTANCE, config).result().ifPresent(encoded -> tag.put("network", encoded));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        config = tag.contains("network")
                ? NetworkConfig.CODEC.parse(NbtOps.INSTANCE, tag.get("network")).result().orElse(NetworkConfig.EMPTY)
                : NetworkConfig.EMPTY;
        if (network != null) {
            network.invalidate();
        }
    }

    /** Its lines reach to everything it is bound to, so it is drawn wherever it is in view or not. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return INFINITE_EXTENT_AABB;
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
