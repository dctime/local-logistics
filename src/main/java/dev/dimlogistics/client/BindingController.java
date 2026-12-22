package dev.dimlogistics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.dimlogistics.DimensionalLogistics;
import dev.dimlogistics.core.Selector;
import dev.dimlogistics.logic.NetworkConfig;
import dev.dimlogistics.logic.Node;
import dev.dimlogistics.logic.SelectMode;
import dev.dimlogistics.logic.Selection;
import dev.dimlogistics.network.ModNetwork;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Binding with the icosahedron in hand: shift and the wheel change the mode, alt and the wheel the distance
 * of picks in the air, a left-click lets go of the place it points at. Bound places show as frames.
 */
@EventBusSubscriber(modid = DimensionalLogistics.MOD_ID, value = Dist.CLIENT)
public final class BindingController {
    private static final int[] KIND_COLORS = {0xFF7FD4FF, 0xFF7DFFB0, 0xFFFFE27A, 0xFFFFA64D, 0xFFD070FF};
    private static final int POINTED = 0xFFFF4A4A;

    private BindingController() {}

    private static ItemStack mainHand(Player player) {
        ItemStack stack = player.getMainHandItem();
        return stack.is(DimensionalLogistics.ICOSAHEDRON_ITEM.get()) ? stack : ItemStack.EMPTY;
    }

    @SubscribeEvent
    static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.screen != null) {
            return;
        }
        ItemStack stack = mainHand(player);
        int step = (int) Math.signum(event.getScrollDeltaY());
        if (stack.isEmpty() || step == 0) {
            return;
        }
        SelectMode mode = Selector.mode(stack);
        int distance = Selector.distance(stack);
        if (Screen.hasAltDown()) {
            distance = Math.clamp(distance + step, Selector.MIN_DISTANCE, Selector.MAX_DISTANCE);
            player.displayClientMessage(Component.translatable("message.dimensional_logistics.distance", distance), true);
        } else if (player.isShiftKeyDown()) {
            mode = mode.cycle(-step);
            player.displayClientMessage(Component.translatable("message.dimensional_logistics.mode", Component.translatable(mode.translationKey())), true);
        } else {
            return;
        }
        // Shown at once; the server sets the same on its copy of the item.
        stack.set(DimensionalLogistics.SELECT_MODE.get(), mode);
        stack.set(DimensionalLogistics.SELECT_DISTANCE.get(), distance);
        ModNetwork.send(new ModNetwork.SelectModePayload(mode, distance));
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        if (event.isUseItem() && player.isShiftKeyDown()) {
            // Shift and right-click on a place already bound names it instead of binding it again.
            ItemStack stack = mainHand(player);
            Node node = stack.isEmpty() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND ? null : boundAt(minecraft, player, Selector.config(stack));
            if (node != null) {
                event.setCanceled(true);
                event.setSwingHand(false);
                minecraft.setScreen(new RenameScreen(node, Labels.name(node, minecraft.level::getBlockState)));
            }
            return;
        }
        if (!event.isAttack()) {
            return;
        }
        ItemStack stack = mainHand(player);
        if (stack.isEmpty()) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        Node node = pointed(player, Selector.config(stack));
        if (node != null) {
            ModNetwork.send(new ModNetwork.UnbindPayload(node.id()));
        } else if (stack.has(DimensionalLogistics.CORNER.get())) {
            ModNetwork.send(new ModNetwork.UnbindPayload(-1));
        }
    }

    /** The bound place under the crosshair: the smallest one holding the block looked at, or one pointed at in the air. */
    @Nullable
    static Node boundAt(Minecraft minecraft, Player player, NetworkConfig config) {
        if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            Node best = null;
            for (Node node : config.nodes()) {
                if (node.selection().contains(hit.getBlockPos()) && (best == null || node.selection().size() < best.selection().size())) {
                    best = node;
                }
            }
            return best;
        }
        return pointed(player, config);
    }

    /** Where a right-click would put the icosahedron down, or null where it would do something else. */
    @Nullable
    static BlockPos placeAt(Minecraft minecraft, Player player, ItemStack stack) {
        net.minecraft.world.level.Level level = minecraft.level;
        BlockPos pos;
        if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(hit.getBlockPos());
            if (state.is(DimensionalLogistics.ICOSAHEDRON.get()) || state.getMenuProvider(level, hit.getBlockPos()) != null
                    || level.getBlockEntity(hit.getBlockPos()) instanceof net.minecraft.world.MenuProvider) {
                return null;
            }
            pos = state.canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
        } else {
            pos = Selector.remotePoint(player, Selector.distance(stack));
        }
        net.minecraft.world.level.block.state.BlockState there = level.getBlockState(pos);
        return level.isInWorldBounds(pos) && there.canBeReplaced() && !there.is(DimensionalLogistics.ICOSAHEDRON.get()) ? pos : null;
    }

    /** A name over a place, always facing the camera; pose is already moved so that at is where it shows. */
    static void label(PoseStack pose, MultiBufferSource buffers, Vec3 at, Component text, int color) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(minecraft.gameRenderer.getMainCamera().rotation());
        pose.scale(0.025F, -0.025F, 0.025F);
        // Faint through walls, full where it can be seen, as name tags are.
        font.drawInBatch(text, -font.width(text) / 2F, 0, (color & 0xFFFFFF) | 0x50000000, false, pose.last().pose(), buffers,
                Font.DisplayMode.SEE_THROUGH, 0x60000000, 0xF000F0);
        font.drawInBatch(text, -font.width(text) / 2F, 0, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, 0xF000F0);
        pose.popPose();
    }

    /** The bound place the player looks at, if any; the nearest one along the view. */
    @Nullable
    public static Node pointed(Player player, NetworkConfig config) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1).scale(64));
        Node best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Node node : config.nodes()) {
            AABB box = node.selection().box().inflate(0.02);
            double distance;
            if (box.contains(eye)) {
                distance = 0;
            } else {
                Optional<Vec3> hit = box.clip(eye, end);
                if (hit.isEmpty()) {
                    continue;
                }
                distance = hit.get().distanceToSqr(eye);
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = node;
            }
        }
        return best;
    }

    /** Where a pick would land now: the block looked at, or for remote picks the place in the air. */
    private static BlockPos target(Minecraft minecraft, LocalPlayer player, ItemStack stack, boolean remote) {
        HitResult hit = minecraft.hitResult;
        if (!remote && hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            return block.getBlockPos();
        }
        return Selector.remotePoint(player, Selector.distance(stack));
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        ItemStack stack = Selector.held(player);
        if (stack.isEmpty()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f matrix = pose.last().pose();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(RenderType.debugQuads());
        Draw.View view = new Draw.View(camera, false);
        NetworkConfig config = Selector.config(stack);
        Node pointed = stack == player.getMainHandItem() ? pointed(player, config) : null;
        for (Node node : config.nodes()) {
            AABB box = node.selection().box().inflate(0.015);
            int color = node == pointed ? POINTED : KIND_COLORS[node.selection().kind().ordinal()];
            Draw.box(out, matrix, view, box, node == pointed ? 0.04 : 0.025, color, 0.9F);
            Draw.fill(out, matrix, box, color, node == pointed ? 0.18F : 0.07F);
        }
        // Where right-click would put it down, with the lines it would have.
        if (!player.isShiftKeyDown() && stack == player.getMainHandItem()) {
            BlockPos at = placeAt(minecraft, player, stack);
            if (at != null) {
                double time = (minecraft.level.getGameTime() % 240000 + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20.0;
                Vec3 center = Vec3.atCenterOf(at);
                Draw.icosahedron(out, matrix, center, 0.27, time * 0.5, 0.45F);
                Draw.box(out, matrix, view, new AABB(at).inflate(0.01), 0.02, FlowLines.SKY, 0.5F);
                for (Node node : config.nodes()) {
                    boolean reach = node.selection().inRange(at, dev.dimlogistics.Config.range());
                    Draw.beam(out, matrix, view, center, node.selection().center(), 0.025, reach ? FlowLines.SKY : POINTED, 0.4F);
                }
            }
        }
        SelectMode mode = Selector.mode(stack);
        if (mode == SelectMode.REMOTE || mode == SelectMode.AREA) {
            BlockPos target = target(minecraft, player, stack, mode == SelectMode.REMOTE);
            BlockPos corner = stack.get(DimensionalLogistics.CORNER.get());
            AABB box = corner != null && mode == SelectMode.AREA ? Selection.area(corner, target).box() : new AABB(target);
            Draw.box(out, matrix, view, box.inflate(0.01), 0.03, 0xFFFFFFFF, 0.85F);
            Draw.fill(out, matrix, box.inflate(0.01), 0xFFFFFFFF, 0.08F);
        }
        buffers.endBatch(RenderType.debugQuads());
        // Names, so that two chests that look the same can be told apart.
        Vec3 eye = player.getEyePosition();
        for (Node node : config.nodes()) {
            AABB box = node.selection().box();
            Vec3 top = new Vec3((box.minX + box.maxX) / 2, box.maxY + 0.3, (box.minZ + box.maxZ) / 2);
            if (top.distanceToSqr(eye) < 48 * 48) {
                label(pose, buffers, top, Labels.name(node, minecraft.level::getBlockState), node == pointed ? 0xFFFF8080 : 0xFFFFFFFF);
            }
        }
        buffers.endBatch();
        pose.popPose();
    }

    /** A line above the hotbar while the icosahedron is held: the mode and how to change it. */
    public static void drawHud(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.screen != null || minecraft.options.hideGui) {
            return;
        }
        ItemStack stack = mainHand(player);
        if (stack.isEmpty()) {
            return;
        }
        Font font = minecraft.font;
        SelectMode mode = Selector.mode(stack);
        Component line = Component.translatable("hud.dimensional_logistics.mode", Component.translatable(mode.translationKey()),
                Selector.config(stack).nodes().size());
        Component hint = Component.translatable(mode == SelectMode.REMOTE || mode == SelectMode.AREA
                ? "hud.dimensional_logistics.hint_distance" : "hud.dimensional_logistics.hint", Selector.distance(stack));
        // Above the action bar line (guiHeight - 72), where the messages about binding show.
        int y = graphics.guiHeight() - 98;
        int width = Math.max(font.width(line), font.width(hint)) + 10;
        int x = (graphics.guiWidth() - width) / 2;
        graphics.fill(x, y - 3, x + width, y + 21, 0x90100A1C);
        graphics.drawCenteredString(font, line, graphics.guiWidth() / 2, y, 0xFFE2D4FF);
        graphics.drawCenteredString(font, hint, graphics.guiWidth() / 2, y + 11, 0xFF9C8CC0);
    }
}
