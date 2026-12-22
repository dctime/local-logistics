package dev.locallogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Everything an icosahedron knows: the places it is bound to and how it shares. Kept on the item while it is carried. */
public record NetworkConfig(List<Node> nodes, Sharing sharing, int nextId, boolean enabled) {
    public static final int MAX_NODES = 256;
    public static final NetworkConfig EMPTY = new NetworkConfig(List.of(), Sharing.EVEN, 1, true);

    public static final Codec<NetworkConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Node.CODEC.listOf().optionalFieldOf("nodes", List.of()).forGetter(NetworkConfig::nodes),
            Sharing.CODEC.optionalFieldOf("sharing", Sharing.EVEN).forGetter(NetworkConfig::sharing),
            Codec.INT.optionalFieldOf("next_id", 1).forGetter(NetworkConfig::nextId),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(NetworkConfig::enabled)
    ).apply(i, NetworkConfig::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkConfig> STREAM_CODEC = StreamCodec.composite(
            Node.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_NODES)), NetworkConfig::nodes,
            Sharing.STREAM_CODEC, NetworkConfig::sharing,
            ByteBufCodecs.VAR_INT, NetworkConfig::nextId,
            ByteBufCodecs.BOOL, NetworkConfig::enabled,
            NetworkConfig::new);

    public NetworkConfig {
        nodes = List.copyOf(nodes);
    }

    @Nullable
    public Node node(int id) {
        for (Node node : nodes) {
            if (node.id() == id) {
                return node;
            }
        }
        return null;
    }

    /** Null when there is no room for more. */
    @Nullable
    public NetworkConfig add(Selection selection) {
        if (nodes.size() >= MAX_NODES) {
            return null;
        }
        List<Node> changed = new ArrayList<>(nodes);
        changed.add(new Node(nextId, selection, "", Map.of()));
        return new NetworkConfig(changed, sharing, nextId + 1, enabled);
    }

    public NetworkConfig remove(int id) {
        return new NetworkConfig(nodes.stream().filter(node -> node.id() != id).toList(), sharing, nextId, enabled);
    }

    /** Changes the name and faces of the node with the same id; where it is stays as it was. */
    public NetworkConfig edit(Node edited) {
        return new NetworkConfig(nodes.stream()
                .map(node -> node.id() == edited.id() ? new Node(node.id(), node.selection(), edited.name(), edited.faces()) : node)
                .toList(), sharing, nextId, enabled);
    }

    public NetworkConfig withSharing(Sharing sharing) {
        return new NetworkConfig(nodes, sharing, nextId, enabled);
    }

    public NetworkConfig withEnabled(boolean enabled) {
        return new NetworkConfig(nodes, sharing, nextId, enabled);
    }

    public boolean has(Selection selection) {
        return nodes.stream().anyMatch(node -> node.selection().sameAs(selection));
    }
}
