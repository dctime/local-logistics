package dev.locallogistics.port;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * A cauldron as a tank of one bucket of water or lava, as NeoForge offers it on 1.21; Forge 1.20.1 does not.
 * Only a full cauldron can be drained and only an empty one filled, a whole bucket at a time.
 */
public record CauldronFluids(Level level, BlockPos pos) implements IFluidHandler {
    private static final int BUCKET = 1000;

    @Nullable
    public static IFluidHandler at(Level level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        return block == Blocks.CAULDRON || block == Blocks.WATER_CAULDRON || block == Blocks.LAVA_CAULDRON
                ? new CauldronFluids(level, pos.immutable()) : null;
    }

    private FluidStack held() {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.WATER_CAULDRON) && state.getValue(LayeredCauldronBlock.LEVEL) == LayeredCauldronBlock.MAX_FILL_LEVEL) {
            return new FluidStack(Fluids.WATER, BUCKET);
        }
        if (state.is(Blocks.LAVA_CAULDRON)) {
            return new FluidStack(Fluids.LAVA, BUCKET);
        }
        return FluidStack.EMPTY;
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return held();
    }

    @Override
    public int getTankCapacity(int tank) {
        return BUCKET;
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return stack.getFluid() == Fluids.WATER || stack.getFluid() == Fluids.LAVA;
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource.getAmount() < BUCKET || !isFluidValid(0, resource) || !level.getBlockState(pos).is(Blocks.CAULDRON)) {
            return 0;
        }
        if (action.execute()) {
            Fluid fluid = resource.getFluid();
            level.setBlockAndUpdate(pos, fluid == Fluids.WATER
                    ? Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, LayeredCauldronBlock.MAX_FILL_LEVEL)
                    : Blocks.LAVA_CAULDRON.defaultBlockState());
        }
        return BUCKET;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        FluidStack held = held();
        return held.isEmpty() || !held.isFluidEqual(resource) ? FluidStack.EMPTY : drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        FluidStack held = held();
        if (held.isEmpty() || maxDrain < BUCKET) {
            return FluidStack.EMPTY;
        }
        if (action.execute()) {
            level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
        }
        return held;
    }
}
