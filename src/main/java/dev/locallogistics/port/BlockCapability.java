package dev.locallogistics.port;

import java.util.function.BiFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/**
 * Something a block can be asked for from one side, as block capabilities are on NeoForge;
 * on Forge 1.20.1 a block entity's capability, or anything else a block entity can hand over.
 */
public final class BlockCapability<T, C> {
    private final BiFunction<BlockEntity, Direction, LazyOptional<T>> lookup;
    @Nullable
    private final BiFunction<Level, BlockPos, T> blocks;

    private BlockCapability(BiFunction<BlockEntity, Direction, LazyOptional<T>> lookup, @Nullable BiFunction<Level, BlockPos, T> blocks) {
        this.lookup = lookup;
        this.blocks = blocks;
    }

    private BlockCapability(BiFunction<BlockEntity, Direction, LazyOptional<T>> lookup) {
        this(lookup, null);
    }

    /** The same, and for blocks without a block entity what the given function finds there, asked anew each time. */
    public BlockCapability<T, C> orBlocks(BiFunction<Level, BlockPos, T> blocks) {
        return new BlockCapability<>(lookup, blocks);
    }

    /** For blocks without a block entity; never kept, as the block can change at any time. */
    @Nullable
    T fromBlock(Level level, BlockPos pos) {
        return blocks == null || !level.isLoaded(pos) || level.getBlockEntity(pos) != null ? null : blocks.apply(level, pos);
    }

    public static <T> BlockCapability<T, Direction> of(Capability<T> capability) {
        return new BlockCapability<>((entity, side) -> entity.getCapability(capability, side));
    }

    /** For mods that put what they offer on the block entity itself rather than in a capability. */
    public static <T> BlockCapability<T, Direction> direct(BiFunction<BlockEntity, Direction, T> lookup) {
        return new BlockCapability<>((entity, side) -> {
            T found = lookup.apply(entity, side);
            return found == null ? LazyOptional.empty() : LazyOptional.of(() -> found);
        });
    }

    LazyOptional<T> find(Level level, BlockPos pos, @Nullable Direction side) {
        if (!level.isLoaded(pos)) {
            return LazyOptional.empty();
        }
        BlockEntity entity = level.getBlockEntity(pos);
        return entity == null ? LazyOptional.empty() : lookup.apply(entity, side);
    }

    @Nullable
    public T get(Level level, BlockPos pos, @Nullable Direction side) {
        T found = find(level, pos, side).resolve().orElse(null);
        return found != null ? found : fromBlock(level, pos);
    }
}
