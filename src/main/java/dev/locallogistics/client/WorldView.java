package dev.locallogistics.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.locallogistics.Config;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Selection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * A small copy of the world around an icosahedron: the blocks it is bound to, the lines with what flows,
 * and a name over every place. It can be turned, moved and zoomed, and tells which place is under the mouse.
 */
public final class WorldView {
    private static final int MAX_BLOCKS = 6000;
    private static final int MAX_BLOCKS_PER_PLACE = 2048;

    private final NetworkHandle handle;
    public float yaw = -35;
    public float pitch = 28;
    public float zoom = 1;
    private double panX;
    private double panY;
    private int x;
    private int y;
    private int width;
    private int height;
    private Matrix4f matrix = new Matrix4f();
    private final Map<Integer, float[]> screenBoxes = new HashMap<>();
    @Nullable
    public Node hovered;
    @Nullable
    public Node selected;
    /** Lit from the side panel: a place in the list, or a flow whose two ends light up. */
    @Nullable
    public Node listHovered;
    @Nullable
    public dev.locallogistics.transfer.Flow focusFlow;
    /** The place whose line is under the mouse. */
    @Nullable
    public Node hoveredLine;

    public WorldView(NetworkHandle handle) {
        this.handle = handle;
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public boolean isInside(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private AABB bounds() {
        AABB box = new AABB(handle.hub());
        for (Node node : handle.config().nodes()) {
            box = box.minmax(node.selection().box());
        }
        return box;
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, double time) {
        Minecraft minecraft = Minecraft.getInstance();
        AABB bounds = bounds();
        Vec3 middle = bounds.getCenter();
        double size = Math.max(3, new Vec3(bounds.getXsize(), bounds.getYsize(), bounds.getZsize()).length());
        float scale = (float) (Math.min(width, height) * 0.85 / size * zoom);

        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        Ui.scissor(graphics, x, y, x + width, y + height);
        PoseStack pose = graphics.pose();
        Matrix4f outer = new Matrix4f(pose.last().pose());
        pose.pushPose();
        pose.translate(x + width / 2F + panX, y + height / 2F + panY, 400);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-middle.x, -middle.y, -middle.z);
        matrix = outer.invert().mul(pose.last().pose());

        Lighting.setupFor3DItems();
        int drawn = 0;
        for (Node node : handle.config().nodes()) {
            int[] here = {0};
            int[] total = {drawn};
            node.selection().forEach(pos -> {
                if (here[0] >= MAX_BLOCKS_PER_PLACE || total[0] >= MAX_BLOCKS) {
                    return;
                }
                BlockState state = handle.state(pos);
                if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) {
                    return;
                }
                here[0]++;
                total[0]++;
                pose.pushPose();
                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                // Blocks drawn by a block entity renderer (chests, signs...) are drawn by it, so they face the way they do in the world.
                net.minecraft.world.level.block.entity.BlockEntity entity = state.hasBlockEntity() ? handle.blockEntity(pos, state) : null;
                net.minecraft.client.renderer.blockentity.BlockEntityRenderer<net.minecraft.world.level.block.entity.BlockEntity> renderer =
                        entity == null || entity instanceof dev.locallogistics.core.IcosahedronBlockEntity ? null
                                : minecraft.getBlockEntityRenderDispatcher().getRenderer(entity);
                if (state.getRenderShape() == RenderShape.MODEL || renderer == null) {
                    minecraft.getBlockRenderer().renderSingleBlock(state, pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT,
                            OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
                }
                if (renderer != null) {
                    try {
                        renderer.render(entity, 0, pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                    } catch (RuntimeException ignored) {
                        // A renderer that needs more of the world than a preview has; the block is drawn without it.
                    }
                }
                pose.popPose();
            });
            drawn = total[0];
        }
        graphics.flush();

        Vector3f toViewer = new Matrix4f(matrix).invert().transformDirection(new Vector3f(0, 0, 1)).normalize();
        Draw.View view = new Draw.View(new Vec3(toViewer.x, toViewer.y, toViewer.z), true);
        VertexConsumer out = graphics.bufferSource().getBuffer(RenderType.debugQuads());
        Matrix4f flat = pose.last().pose();
        double unit = 1 / Math.max(0.6, scale / 22.0);
        FlowLines.draw(out, flat, view, Vec3.atCenterOf(handle.hub()), FlowLines.of(handle.config(), handle.flows(), handle.hub()),
                Vec3.ZERO, time, 1, unit);
        Vec3 hubCenter = Vec3.atCenterOf(handle.hub());
        for (Node node : handle.config().nodes()) {
            if (lit(node) && node.selection().inRange(handle.hub(), Config.range())) {
                Draw.beam(out, flat, view, hubCenter, node.selection().center(), 0.07 * unit, 0xFFFFFFFF, 0.85F);
            }
        }
        for (Node node : handle.config().nodes()) {
            boolean lit = lit(node);
            AABB box = node.selection().box().inflate(0.02);
            int color = node.selection().inRange(handle.hub(), Config.range()) ? (lit ? 0xFFFFFFFF : 0xFFB98CFF) : Ui.DANGER;
            Draw.box(out, flat, view, box, (lit ? 0.05 : 0.025) * unit, color, lit ? 1 : 0.7F);
            if (lit || node.selection().kind() == Selection.Kind.REMOTE || node.selection().kind() == Selection.Kind.AREA) {
                Draw.fill(out, flat, box, color, lit ? 0.16F : 0.06F);
            }
        }
        Draw.icosahedron(out, flat, Vec3.atCenterOf(handle.hub()), 0.32, time * 0.5, 1);
        graphics.flush();
        pose.popPose();
        Lighting.setupForFlatItems();

        updateScreenBoxes();
        hovered = isInside(mouseX, mouseY) ? nodeAt(mouseX, mouseY) : null;
        hoveredLine = hovered == null && isInside(mouseX, mouseY) ? lineAt(mouseX, mouseY) : null;
        drawNames(graphics);
        graphics.disableScissor();
    }

    private boolean lit(Node node) {
        return node == hovered || node == hoveredLine || (listHovered != null && node.id() == listHovered.id())
                || (selected != null && node.id() == selected.id()) || (focusFlow != null && focusFlow.touches(node.id()));
    }

    /** The place whose line from the icosahedron passes within a few pixels of the mouse. */
    @Nullable
    private Node lineAt(double mouseX, double mouseY) {
        Vector3f hub = project(Vec3.atCenterOf(handle.hub()));
        Node best = null;
        double bestDistance = 4;
        for (Node node : handle.config().nodes()) {
            Vector3f end = project(node.selection().center());
            double dx = end.x - hub.x;
            double dy = end.y - hub.y;
            double length = dx * dx + dy * dy;
            double t = length < 1e-6 ? 0 : dev.locallogistics.J17.clamp(((mouseX - hub.x) * dx + (mouseY - hub.y) * dy) / length, 0, 1);
            double distance = Math.hypot(mouseX - (hub.x + t * dx), mouseY - (hub.y + t * dy));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = node;
            }
        }
        return best;
    }

    /** Where a place was drawn last frame, as min x, min y, max x, max y on the screen; null if not drawn. */
    @Nullable
    public float[] screenBox(int id) {
        return screenBoxes.get(id);
    }

    private Vector3f project(Vec3 point) {
        return matrix.transformPosition(new Vector3f((float) point.x, (float) point.y, (float) point.z));
    }

    private void updateScreenBoxes() {
        screenBoxes.clear();
        for (Node node : handle.config().nodes()) {
            AABB box = node.selection().box();
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int i = 0; i < 8; i++) {
                Vector3f p = project(new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ));
                minX = Math.min(minX, p.x);
                minY = Math.min(minY, p.y);
                maxX = Math.max(maxX, p.x);
                maxY = Math.max(maxY, p.y);
            }
            screenBoxes.put(node.id(), new float[]{minX, minY, maxX, maxY});
        }
    }

    /** The place under the mouse; the smallest one when places overlap on the screen. */
    @Nullable
    public Node nodeAt(double mouseX, double mouseY) {
        Node best = null;
        float bestArea = Float.MAX_VALUE;
        for (Node node : handle.config().nodes()) {
            float[] box = screenBoxes.get(node.id());
            if (box == null || mouseX < box[0] - 2 || mouseX > box[2] + 2 || mouseY < box[1] - 2 || mouseY > box[3] + 2) {
                continue;
            }
            float area = (box[2] - box[0]) * (box[3] - box[1]);
            if (area < bestArea) {
                bestArea = area;
                best = node;
            }
        }
        return best;
    }

    private void drawNames(GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 900);
        for (Node node : handle.config().nodes()) {
            AABB box = node.selection().box();
            Vector3f at = project(new Vec3(box.getCenter().x, box.maxY + 0.25, box.getCenter().z));
            boolean inRange = node.selection().inRange(handle.hub(), Config.range());
            Component name = Labels.name(node, handle::state);
            String text = Ui.trim(font, name.getString(), 90);
            float scale = 0.7F;
            int w = font.width(text);
            graphics.pose().pushPose();
            graphics.pose().translate(at.x, at.y - 6, 0);
            graphics.pose().scale(scale, scale, 1);
            int color = !inRange ? Ui.DANGER : lit(node) ? 0xFFFFFFFF : 0xFFE2D4FF;
            graphics.fill(-w / 2 - 2, -1, w / 2 + 2, 9, 0xB0101018);
            graphics.drawString(font, text, -w / 2, 0, color, false);
            graphics.pose().popPose();
        }
        graphics.pose().popPose();
    }

    public void drag(int button, double dx, double dy) {
        if (button == 0) {
            yaw += (float) dx * 0.8F;
            pitch = dev.locallogistics.J17.clamp(pitch + (float) dy * 0.8F, -89, 89);
        } else {
            panX += dx;
            panY += dy;
        }
    }

    public void scroll(double amount) {
        zoom = dev.locallogistics.J17.clamp(zoom * (float) Math.pow(1.15, amount), 0.3F, 8);
    }
}
