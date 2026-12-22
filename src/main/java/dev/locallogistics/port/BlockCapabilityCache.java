package dev.locallogistics.port;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.util.LazyOptional;

/** Keeps what a block offers until the block lets go of it. */
public final class BlockCapabilityCache<T, C> {
    private final BlockCapability<T, Direction> capability;
    private final ServerLevel level;
    private final BlockPos pos;
    private final Direction side;
    private LazyOptional<T> cached = LazyOptional.empty();

    private BlockCapabilityCache(BlockCapability<T, Direction> capability, ServerLevel level, BlockPos pos, Direction side) {
        this.capability = capability;
        this.level = level;
        this.pos = pos;
        this.side = side;
    }

    public static <T> BlockCapabilityCache<T, Direction> create(BlockCapability<T, Direction> capability, ServerLevel level, BlockPos pos, Direction side) {
        return new BlockCapabilityCache<>(capability, level, pos, side);
    }

    @Nullable
    public T getCapability() {
        if (!cached.isPresent()) {
            cached = capability.find(level, pos, side);
        }
        T found = cached.resolve().orElse(null);
        return found != null ? found : capability.fromBlock(level, pos);
    }
}
