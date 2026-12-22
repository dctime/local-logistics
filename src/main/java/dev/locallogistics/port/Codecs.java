package dev.locallogistics.port;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

/** Network codecs that 1.20.5 and later keep on the classes themselves. */
public final class Codecs {
    private Codecs() {}

    private static FriendlyByteBuf wrap(ByteBuf buf) {
        return buf instanceof FriendlyByteBuf friendly ? friendly : new FriendlyByteBuf(buf);
    }

    public static final StreamCodec<ByteBuf, BlockPos> BLOCK_POS = StreamCodec.of((buf, pos) -> wrap(buf).writeBlockPos(pos), buf -> wrap(buf).readBlockPos());
    /** Item stacks with their data, empty ones too. */
    public static final StreamCodec<ByteBuf, ItemStack> ITEM_STACK = StreamCodec.of((buf, stack) -> wrap(buf).writeItem(stack), buf -> wrap(buf).readItem());
    public static final StreamCodec<ByteBuf, FluidStack> FLUID_STACK = StreamCodec.of((buf, stack) -> stack.writeToPacket(wrap(buf)), buf -> FluidStack.readFromPacket(wrap(buf)));
}
