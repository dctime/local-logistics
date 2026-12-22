package dev.locallogistics;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config: stored per world and synced to clients. */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue RANGE = BUILDER
            .comment("How far an icosahedron reaches in every direction, in blocks. The range is a cube.")
            .defineInRange("range", 32, 4, 128);

    private static final ModConfigSpec.IntValue WORLD_BLOCKS = BUILDER
            .comment("How many blocks of a bound place the world face looks at each tick, for breaking or placing blocks. High enough that areas change at once.")
            .defineInRange("worldBlocksEachTick", 32768, 1, 274625);

    public static final ModConfigSpec.IntValue CONNECTED_LIMIT = BUILDER
            .comment("The most blocks that one connected selection can hold.")
            .defineInRange("connectedLimit", 1024, 1, 4096);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {}

    public static int range() {
        return SPEC.isLoaded() ? RANGE.get() : 32;
    }

    public static int worldBlocksPerTick() {
        return SPEC.isLoaded() ? WORLD_BLOCKS.get() : 32768;
    }

    public static int connectedLimit() {
        return SPEC.isLoaded() ? CONNECTED_LIMIT.get() : 1024;
    }
}
