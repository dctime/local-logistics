package dev.locallogistics.core;

import dev.locallogistics.logic.NetworkConfig;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * The icosahedron in hand. Shift and right-click binds places, right-click places it,
 * also in the air, where it brings everything it is bound to along.
 */
public class IcosahedronItem extends BlockItem {
    public IcosahedronItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isSecondaryUseActive()) {
            if (player instanceof ServerPlayer server) {
                Selector.click(server, context.getHand(), context.getClickedPos());
            }
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }
        return super.useOn(context);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            if (player instanceof ServerPlayer server) {
                Selector.click(server, hand, null);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        // Into the air, where it floats.
        BlockPos at = Selector.remotePoint(player, Selector.distance(stack));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        InteractionResult placed = place(new BlockPlaceContext(player, hand, stack, hit));
        return placed.consumesAction() ? InteractionResultHolder.sidedSuccess(stack, level.isClientSide) : InteractionResultHolder.pass(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return !Selector.config(stack).nodes().isEmpty();
    }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        NetworkConfig config = Selector.config(stack);
        tooltip.add(Component.translatable("tooltip.local_logistics.mode", Component.translatable(Selector.mode(stack).translationKey()))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable("tooltip.local_logistics.bound", config.nodes().size()).withStyle(ChatFormatting.GRAY));
        for (int i = 1; i <= 4; i++) {
            tooltip.add(Component.translatable("tooltip.local_logistics.hint." + i).withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
