package dev.locallogistics.client;

import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Sharing;
import dev.locallogistics.network.ModNetwork;
import dev.locallogistics.transfer.Flow;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What the screens show and change: a real icosahedron, or one made up for the tome. */
public interface NetworkHandle {
    BlockPos hub();

    NetworkConfig config();

    List<Flow> flows();

    BlockState state(BlockPos pos);

    boolean valid();

    void editNode(Node node);

    void removeNode(int id);

    void setSharing(Sharing sharing);

    void setEnabled(boolean enabled);

    /** The block entity at pos for drawing it as it stands, or null. */
    @javax.annotation.Nullable
    net.minecraft.world.level.block.entity.BlockEntity blockEntity(BlockPos pos, BlockState state);

    /** The icosahedron at pos in the world the player is in. */
    static NetworkHandle live(BlockPos pos) {
        return new NetworkHandle() {
            private IcosahedronBlockEntity entity() {
                return Minecraft.getInstance().level != null && Minecraft.getInstance().level.getBlockEntity(pos) instanceof IcosahedronBlockEntity hub ? hub : null;
            }

            @Override
            public BlockPos hub() {
                return pos;
            }

            @Override
            public NetworkConfig config() {
                IcosahedronBlockEntity hub = entity();
                return hub == null ? NetworkConfig.EMPTY : hub.config();
            }

            @Override
            public List<Flow> flows() {
                IcosahedronBlockEntity hub = entity();
                return hub == null ? List.of() : hub.clientFlows();
            }

            @Override
            public BlockState state(BlockPos at) {
                return Minecraft.getInstance().level.getBlockState(at);
            }

            @Override
            public boolean valid() {
                return entity() != null;
            }

            @Override
            public void editNode(Node node) {
                IcosahedronBlockEntity hub = entity();
                if (hub != null) {
                    // Shown at once; the server sends the same back.
                    hub.setConfig(hub.config().edit(node));
                }
                ModNetwork.send(new ModNetwork.EditNodePayload(pos, node));
            }

            @Override
            public void removeNode(int id) {
                IcosahedronBlockEntity hub = entity();
                if (hub != null) {
                    hub.setConfig(hub.config().remove(id));
                }
                ModNetwork.send(new ModNetwork.RemoveNodePayload(pos, id));
            }

            @Override
            public void setSharing(Sharing sharing) {
                IcosahedronBlockEntity hub = entity();
                if (hub != null) {
                    hub.setConfig(hub.config().withSharing(sharing));
                }
                ModNetwork.send(new ModNetwork.SharingPayload(pos, sharing));
            }

            @Override
            public void setEnabled(boolean enabled) {
                IcosahedronBlockEntity hub = entity();
                if (hub != null) {
                    hub.setConfig(hub.config().withEnabled(enabled));
                }
                ModNetwork.send(new ModNetwork.EnabledPayload(pos, enabled));
            }

            @Override
            public net.minecraft.world.level.block.entity.BlockEntity blockEntity(BlockPos at, BlockState state) {
                return Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getBlockEntity(at);
            }
        };
    }

    /** A network that only lives on a page of the tome; changes stay there. */
    final class Preview implements NetworkHandle {
        private final BlockPos hub;
        private NetworkConfig config;
        private List<Flow> flows;
        private final Map<BlockPos, BlockState> blocks;

        public Preview(BlockPos hub, NetworkConfig config, List<Flow> flows, Map<BlockPos, BlockState> blocks) {
            this.hub = hub;
            this.config = config;
            this.flows = flows;
            this.blocks = blocks;
        }

        @Override
        public BlockPos hub() {
            return hub;
        }

        @Override
        public NetworkConfig config() {
            return config;
        }

        @Override
        public List<Flow> flows() {
            return flows;
        }

        @Override
        public BlockState state(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public boolean valid() {
            return true;
        }

        @Override
        public void editNode(Node node) {
            config = config.edit(node);
        }

        @Override
        public void removeNode(int id) {
            config = config.remove(id);
        }

        @Override
        public void setSharing(Sharing sharing) {
            config = config.withSharing(sharing);
        }

        @Override
        public void setEnabled(boolean enabled) {
            config = config.withEnabled(enabled);
        }

        private final Map<BlockPos, net.minecraft.world.level.block.entity.BlockEntity> entities = new java.util.HashMap<>();

        @Override
        public net.minecraft.world.level.block.entity.BlockEntity blockEntity(BlockPos pos, BlockState state) {
            if (!(state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block) || Minecraft.getInstance().level == null) {
                return null;
            }
            net.minecraft.world.level.block.entity.BlockEntity entity = entities.get(pos);
            if (entity == null || entity.getBlockState() != state) {
                entity = block.newBlockEntity(pos, state);
                if (entity != null) {
                    // Renderers such as the chest's only turn the block the right way with a level set.
                    entity.setLevel(Minecraft.getInstance().level);
                    entities.put(pos, entity);
                }
            }
            return entity;
        }
    }
}
