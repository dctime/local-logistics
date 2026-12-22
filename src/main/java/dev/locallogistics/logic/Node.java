package dev.locallogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One bound place and what each of its faces sends and receives. An empty name means the name of its block. */
public record Node(int id, Selection selection, String name, Map<Face, FaceRules> faces) {
    public static final int MAX_NAME = 32;

    public static final Codec<Node> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(Node::id),
            Selection.CODEC.fieldOf("selection").forGetter(Node::selection),
            Codec.STRING.optionalFieldOf("name", "").forGetter(Node::name),
            Codec.unboundedMap(Face.CODEC, FaceRules.CODEC).optionalFieldOf("faces", Map.of()).forGetter(Node::faces)
    ).apply(i, Node::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, Node> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Node::id,
            Selection.STREAM_CODEC, Node::selection,
            ByteBufCodecs.stringUtf8(MAX_NAME * 4), Node::name,
            ByteBufCodecs.map(HashMap::new, Face.STREAM_CODEC, FaceRules.STREAM_CODEC, Face.values().length), Node::faces,
            Node::new);

    public Node {
        name = name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name;
        EnumMap<Face, FaceRules> kept = new EnumMap<>(Face.class);
        faces.forEach((face, rules) -> {
            if (!rules.isEmpty() && fits(selection, face)) {
                kept.put(face, rules);
            }
        });
        faces = java.util.Collections.unmodifiableMap(kept);
    }

    /** Another icosahedron only has its one face; everything else has no such face. */
    public static boolean fits(Selection selection, Face face) {
        return selection.kind() == Selection.Kind.LINK ? face == Face.LINK : face != Face.LINK;
    }

    public FaceRules rules(Face face) {
        return faces.getOrDefault(face, FaceRules.EMPTY);
    }

    public Node withRules(Face face, FaceRules rules) {
        Map<Face, FaceRules> changed = new EnumMap<>(Face.class);
        changed.putAll(faces);
        changed.put(face, rules);
        return new Node(id, selection, name, changed);
    }

    public Node withName(String name) {
        return new Node(id, selection, name, faces);
    }

    public boolean isLink() {
        return selection.kind() == Selection.Kind.LINK;
    }
}
