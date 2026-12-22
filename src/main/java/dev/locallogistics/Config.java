package dev.locallogistics;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server config: stored per world and synced to clients. */
public final class Config {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.IntValue RANGE = BUILDER
            .comment("How far an icosahedron reaches in every direction, in blocks. The range is a cube.")
            .defineInRange("range", 32, 4, 128);

    private static final ForgeConfigSpec.IntValue WORLD_BLOCKS = BUILDER
            .comment("How many blocks of a bound place the world face looks at each tick, for breaking or placing blocks. High enough that areas change at once.")
            .defineInRange("worldBlocksEachTick", 32768, 1, 274625);

    public static final ForgeConfigSpec.IntValue CONNECTED_LIMIT = BUILDER
            .comment("The most blocks that one connected selection can hold.")
            .defineInRange("connectedLimit", 1024, 1, 4096);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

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
