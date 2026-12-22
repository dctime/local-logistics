package dev.dimlogistics.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.dimlogistics.DimensionalLogistics;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The tome: a row of sigils to choose a chapter, and a small world floating among the stars where a hand shows how
 * the icosahedron is used. Screens that a click opens are drawn by the real screens of the mod.
 */
public class TomeScreen extends Screen {
    private static final int SIDEBAR = 48;
    private static final int SIGIL = 24;
    private static final int GOLD = 0xFFD9B45A;
    private static final int PALE_GOLD = 0xFFF3DC98;
    private static final int DARK_GOLD = 0xFF7A5C22;
    private static final int COVER = 0xFF140B26;
    private static final int GLOW = 0xFFB98CFF;

    /** Kept while the game runs, so that the book opens where it was left. */
    static int chapter;

    private final List<TomeScene> scenes = new ArrayList<>();
    private final TomePreview preview = new TomePreview();
    private TomeScene scene;
    private Vec3[] bounds;
    double time;
    boolean paused;
    private long lastFrame = System.nanoTime();
    private double clock;
    private float yaw = -32;
    private float pitch = 30;
    private float zoom = 1;
    private int bookWidth = 440;
    private int bookHeight = 266;

    public TomeScreen() {
        super(Component.translatable("item.dimensional_logistics.dimensional_tome"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new TomeScreen());
    }

    @Override
    protected void init() {
        bookWidth = Math.min(460, width - 16);
        bookHeight = Math.min(280, height - 12);
        if (scenes.isEmpty()) {
            TomeScenes.ALL.forEach(supplier -> scenes.add(supplier.get()));
        }
        select(Math.min(chapter, scenes.size() - 1));
    }

    /** Shows a chapter at a moment, held still; for looking at pages without playing them. */
    public void show(int index, double at) {
        select(index);
        time = at;
        paused = true;
    }

    public int chapters() {
        return scenes.size();
    }

    public List<Double> steps(int index) {
        return scenes.get(index).steps;
    }

    public double length(int index) {
        return scenes.get(index).length();
    }

    private void select(int index) {
        chapter = index;
        scene = scenes.get(index);
        bounds = scene.bounds();
        time = 0;
        paused = false;
    }

    private int left() {
        return (width - bookWidth) / 2;
    }

    private int top() {
        return (height - bookHeight) / 2;
    }

    private int viewX() {
        return left() + SIDEBAR + 6;
    }

    private int viewY() {
        return top() + 24;
    }

    private int viewWidth() {
        return bookWidth - SIDEBAR - 16;
    }

    private int viewHeight() {
        return bookHeight - 24 - 28;
    }

    private int controlsY() {
        return viewY() + viewHeight() + 9;
    }

    private int sigilY(int index) {
        int step = Math.min(31, (bookHeight - 44 - SIGIL) / Math.max(1, scenes.size() - 1));
        return top() + 22 + index * step;
    }

    private int sigilX() {
        return left() + (SIDEBAR - SIGIL) / 2 + 3;
    }

    // Drawing -------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        long now = System.nanoTime();
        double passed = Math.min(0.1, (now - lastFrame) / 1.0E9);
        clock += passed;
        if (!paused) {
            time += passed;
            if (time > scene.length() + 1.5) {
                time = 0;
            }
        }
        lastFrame = now;
        drawCover(graphics);
        drawSigils(graphics, mouseX, mouseY);
        drawHeader(graphics);
        int x = viewX();
        int y = viewY();
        drawSky(graphics, x, y, viewWidth(), viewHeight());
        TomeScene.State state = scene.at(time);
        drawScene(graphics, state, x, y, viewWidth(), viewHeight());
        graphics.flush();
        drawCaption(graphics, state, x, y, viewWidth(), viewHeight());
        drawFrame(graphics, x, y, viewWidth(), viewHeight());
        drawControls(graphics, mouseX, mouseY);
        int hovered = sigilAt(mouseX, mouseY);
        if (hovered >= 0) {
            graphics.renderTooltip(font, chapterTitle(hovered), mouseX, mouseY);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
    }

    /** Screens drawn into the page must not leave their tooltips to the tome, which would show them in the wrong place. */
    @Override
    public void setTooltipForNextRenderPass(Tooltip tooltip, ClientTooltipPositioner positioner, boolean override) {
        if (!TomePreview.drawing) {
            super.setTooltipForNextRenderPass(tooltip, positioner, override);
        }
    }

    private static Component chapterTitle(int index) {
        return Component.translatable("tome.dimensional_logistics." + TomeScenes.IDS.get(index) + ".title");
    }

    /** Dark leather with a double line of gold and a little star in each corner. */
    private void drawCover(GuiGraphics graphics) {
        int l = left();
        int t = top();
        int r = l + bookWidth;
        int b = t + bookHeight;
        graphics.fill(l - 2, t - 2, r + 2, b + 2, 0xFF07040E);
        graphics.fillGradient(l, t, r, b, 0xFF21123B, COVER);
        graphics.renderOutline(l + 3, t + 3, bookWidth - 6, bookHeight - 6, DARK_GOLD);
        graphics.renderOutline(l + 5, t + 5, bookWidth - 10, bookHeight - 10, GOLD);
        for (int[] corner : new int[][]{{l + 5, t + 5}, {r - 6, t + 5}, {l + 5, b - 6}, {r - 6, b - 6}}) {
            drawStar(graphics, corner[0], corner[1], 3, PALE_GOLD);
        }
        int spine = l + SIDEBAR + 1;
        graphics.fill(spine, t + 14, spine + 1, b - 14, DARK_GOLD);
        for (int i = 0; i < 3; i++) {
            drawStar(graphics, spine, t + 14 + (bookHeight - 28) * (i + 1) / 4, 2, GOLD);
        }
    }

    private static void drawStar(GuiGraphics graphics, int x, int y, int size, int color) {
        graphics.fill(x - size, y, x + size + 1, y + 1, color);
        graphics.fill(x, y - size, x + 1, y + size + 1, color);
        graphics.fill(x - 1, y - 1, x + 2, y + 2, color);
    }

    private void drawSigils(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = sigilX();
        for (int i = 0; i < scenes.size(); i++) {
            int y = sigilY(i);
            boolean selected = i == chapter;
            boolean hovered = sigilAt(mouseX, mouseY) == i;
            int c = SIGIL / 2;
            if (selected) {
                int alpha = (int) (70 + 50 * Math.sin(clock * 3));
                for (int ring = 4; ring >= 1; ring--) {
                    int a = alpha / (ring + 1);
                    drawDiamond(graphics, x + c, y + c, c + ring * 2, (a << 24) | (GLOW & 0xFFFFFF));
                }
            }
            drawDiamond(graphics, x + c, y + c, c + 1, selected ? PALE_GOLD : hovered ? GOLD : DARK_GOLD);
            drawDiamond(graphics, x + c, y + c, c - 1, selected ? 0xFF3A2266 : 0xFF1E1236);
            graphics.renderItem(new ItemStack(TomeScenes.ICONS.get(i).get()), x + c - 8, y + c - 8);
        }
    }

    private static void drawDiamond(GuiGraphics graphics, int x, int y, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = radius - Math.abs(dy);
            graphics.fill(x - half, y + dy, x + half + 1, y + dy + 1, color);
        }
    }

    private int sigilAt(double mouseX, double mouseY) {
        for (int i = 0; i < scenes.size(); i++) {
            int c = SIGIL / 2;
            double dx = Math.abs(mouseX - sigilX() - c);
            double dy = Math.abs(mouseY - sigilY(i) - c);
            if (dx + dy <= c + 2) {
                return i;
            }
        }
        return -1;
    }

    private void drawHeader(GuiGraphics graphics) {
        Component title = chapterTitle(chapter);
        int middle = viewX() + viewWidth() / 2;
        int y = top() + 11;
        int half = font.width(title) / 2;
        graphics.drawString(font, title, middle - half, y, PALE_GOLD, true);
        graphics.fill(viewX() + 8, y + 4, middle - half - 12, y + 5, DARK_GOLD);
        graphics.fill(middle + half + 12, y + 4, viewX() + viewWidth() - 8, y + 5, DARK_GOLD);
        drawStar(graphics, middle - half - 8, y + 4, 2, GOLD);
        drawStar(graphics, middle + half + 8, y + 4, 2, GOLD);
    }

    private void drawSky(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fillGradient(x, y, x + width, y + height, 0xFF0E0A24, 0xFF2A1748);
        for (int i = 0; i < 56; i++) {
            int sx = x + (int) (Mth.frac(Math.sin(i * 12.9898) * 43758.5453) * width);
            int sy = y + (int) (Mth.frac(Math.sin(i * 78.233) * 12543.123) * height);
            double twinkle = 0.5 + 0.5 * Math.sin(clock * (1 + i % 5 * 0.4) + i);
            int alpha = (int) (60 + 160 * twinkle);
            int color = i % 7 == 0 ? 0xC9B4FF : i % 5 == 0 ? 0xFFE7A8 : 0xFFFFFF;
            graphics.fill(sx, sy, sx + 1, sy + 1, (alpha << 24) | color);
        }
    }

    private void drawFrame(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 2900);
        graphics.renderOutline(x - 1, y - 1, width + 2, height + 2, GOLD);
        graphics.renderOutline(x, y, width, height, 0x80B98CFF);
        graphics.renderOutline(x - 3, y - 3, width + 6, height + 6, 0x40D9B45A);
        for (int[] corner : new int[][]{{x - 1, y - 1}, {x + width, y - 1}, {x - 1, y + height}, {x + width, y + height}}) {
            drawStar(graphics, corner[0], corner[1], 3, PALE_GOLD);
        }
        graphics.pose().popPose();
    }

    /** What happens now, at the bottom of the picture like a subtitle. */
    private void drawCaption(GuiGraphics graphics, TomeScene.State state, int x, int y, int width, int height) {
        List<FormattedCharSequence> lines = font.split(state.caption, width - 24);
        if (lines.isEmpty()) {
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 2800);
        int top = y + height - 6 - lines.size() * 10;
        graphics.fillGradient(x, top - 6, x + width, y + height, 0x00100818, 0xC0100818);
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, x + (width - font.width(line)) / 2, top, 0xFFF4ECFF, true);
            top += 10;
        }
        graphics.pose().popPose();
    }

    private int captionHeight(TomeScene.State state) {
        return font.split(state.caption, viewWidth() - 24).size() * 10 + 8;
    }

    private void drawControls(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = viewX();
        int y = controlsY();
        boolean overPlay = isOver(mouseX, mouseY, x, y, 10);
        int playColor = overPlay ? PALE_GOLD : GOLD;
        if (paused) {
            for (int i = 0; i < 4; i++) {
                graphics.fill(x + 2 + i, y + i, x + 3 + i, y + 9 - i, playColor);
                graphics.fill(x + 2, y + i, x + 3 + i, y + 9 - i, playColor);
            }
        } else {
            graphics.fill(x + 2, y, x + 4, y + 9, playColor);
            graphics.fill(x + 6, y, x + 8, y + 9, playColor);
        }
        int replayX = x + 16;
        drawReplay(graphics, replayX, y, isOver(mouseX, mouseY, replayX, y, 10) ? PALE_GOLD : GOLD);
        int barX = barLeft();
        int barRight = x + viewWidth();
        int middle = y + 4;
        graphics.fill(barX, middle, barRight, middle + 1, 0xFF4A3670);
        int head = barX + (int) ((barRight - barX) * Math.min(1, time / scene.length()));
        graphics.fillGradient(barX, middle - 1, head, middle + 2, GOLD, DARK_GOLD);
        for (double step : scene.steps) {
            int sx = barX + (int) ((barRight - barX) * step / scene.length());
            graphics.fill(sx, middle - 2, sx + 1, middle + 3, step <= time ? PALE_GOLD : 0xFF7E68A6);
        }
        int glow = (int) (90 + 60 * Math.sin(clock * 4));
        drawDiamond(graphics, head, middle, 4, (glow << 24) | (GLOW & 0xFFFFFF));
        drawDiamond(graphics, head, middle, 2, PALE_GOLD);
    }

    private static void drawReplay(GuiGraphics graphics, int x, int y, int color) {
        int cx = x + 4;
        int cy = y + 5;
        for (int angle = 40; angle < 360; angle += 12) {
            double radians = Math.toRadians(angle - 90);
            int px = cx + (int) Math.round(Math.cos(radians) * 4);
            int py = cy + (int) Math.round(Math.sin(radians) * 4);
            graphics.fill(px, py, px + 1, py + 1, color);
        }
        graphics.fill(cx, cy - 6, cx + 1, cy - 1, color);
        graphics.fill(cx + 1, cy - 5, cx + 2, cy - 2, color);
        graphics.fill(cx + 2, cy - 4, cx + 3, cy - 3, color);
    }

    private int barLeft() {
        return viewX() + 34;
    }

    private static boolean isOver(double mouseX, double mouseY, int x, int y, int width) {
        return mouseX >= x - 2 && mouseX < x + width + 2 && mouseY >= y - 2 && mouseY < y + 11;
    }

    private void drawScene(GuiGraphics graphics, TomeScene.State state, int x, int y, int width, int height) {
        Vec3 middle = bounds[0].add(bounds[1]).scale(0.5);
        double size = bounds[1].subtract(bounds[0]).length();
        float scale = (float) (Math.min(width * 0.85, height * 1.3) / size * zoom);
        graphics.enableScissor(x, y, x + width, y + height);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + width / 2F, y + height / 2F - 8, 400);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-middle.x, -middle.y, -middle.z);
        Matrix4f matrix = new Matrix4f(pose.last().pose());

        Lighting.setupFor3DItems();
        for (Map.Entry<BlockPos, BlockState> entry : state.blocks.entrySet()) {
            pose.pushPose();
            pose.translate(entry.getKey().getX(), entry.getKey().getY(), entry.getKey().getZ());
            minecraft.getBlockRenderer().renderSingleBlock(entry.getValue(), pose, graphics.bufferSource(),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
        graphics.flush();
        drawLight(graphics, state, matrix);
        pose.popPose();
        Lighting.setupForFlatItems();
        drawOverlay(graphics, state, matrix);
        if (state.gui != null) {
            preview.draw(graphics, state, scene, time, x, y, width, height - captionHeight(state));
        }
        graphics.disableScissor();
    }

    /** Lines, frames and icosahedra, drawn by the same code as in the world. */
    private void drawLight(GuiGraphics graphics, TomeScene.State state, Matrix4f matrix) {
        Vector3f toViewer = new Matrix4f(matrix).invert().transformDirection(new Vector3f(0, 0, 1)).normalize();
        Draw.View view = new Draw.View(new Vec3(toViewer.x, toViewer.y, toViewer.z), true);
        VertexConsumer out = graphics.bufferSource().getBuffer(RenderType.debugQuads());
        double spin = clock * 0.5;
        for (TomeScene.Bound bound : state.bound.values()) {
            AABB box = bound.box().inflate(0.03);
            Draw.box(out, matrix, view, box, 0.04, bound.color(), 0.95F);
            Draw.fill(out, matrix, box, bound.color(), 0.1F);
        }
        if (state.ghost != null) {
            Draw.box(out, matrix, view, state.ghost.inflate(0.02), 0.045, 0xFFFFFFFF, 0.9F);
            Draw.fill(out, matrix, state.ghost.inflate(0.02), 0xFFFFFFFF, 0.1F);
        }
        for (TomeScene.Tint tint : state.tints) {
            drawTint(out, matrix, tint);
        }
        for (BlockPos hub : new BlockPos[]{state.hub, state.secondHub}) {
            if (hub == null) {
                continue;
            }
            Vec3 center = Vec3.atCenterOf(hub).add(0, Math.sin(clock * 1.3) * 0.04, 0);
            Draw.icosahedron(out, matrix, center, 0.3, spin, 1);
        }
        {
            for (TomeScene.Beam beam : state.beams.values()) {
                FlowLines.line(out, matrix, view, beam.hub(), beam.node(), beam.out(), beam.in(), clock, 1.2, 1);
            }
        }
        graphics.flush();
    }

    private static void drawTint(VertexConsumer out, Matrix4f matrix, TomeScene.Tint tint) {
        Direction side = tint.side();
        Vec3 normal = Vec3.atLowerCornerOf(side.getNormal());
        Vec3 center = Vec3.atCenterOf(tint.pos()).add(normal.scale(0.505));
        Vec3 u = Math.abs(normal.y) > 0.5 ? new Vec3(0.5, 0, 0) : new Vec3(0, 0.5, 0);
        Vec3 v = normal.cross(u);
        float alpha = ((tint.color() >>> 24) & 0xFF) / 255F;
        Draw.vertex(out, matrix, center.subtract(u).subtract(v), tint.color(), alpha);
        Draw.vertex(out, matrix, center.add(u).subtract(v), tint.color(), alpha);
        Draw.vertex(out, matrix, center.add(u).add(v), tint.color(), alpha);
        Draw.vertex(out, matrix, center.subtract(u).add(v), tint.color(), alpha);
    }

    /** Things that are flat on the page: items on their way, names, counts and the hand. */
    private void drawOverlay(GuiGraphics graphics, TomeScene.State state, Matrix4f matrix) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(0, 0, 1600);
        for (Map.Entry<BlockPos, Component> name : state.names.entrySet()) {
            Vector3f at = project(matrix, Vec3.atCenterOf(name.getKey()).add(0, -0.15, 0));
            drawSmall(graphics, name.getValue(), at.x, at.y, 0xFFFFFFFF, true);
        }
        for (Map.Entry<Vec3, ItemStack> item : state.ground.entrySet()) {
            Vector3f at = project(matrix, item.getKey());
            drawItem(graphics, item.getValue(), at.x - 5, at.y - 8, 0.65F);
        }
        for (Map.Entry<BlockPos, TomeScene.Label> label : state.labels.entrySet()) {
            Vector3f at = project(matrix, Vec3.atCenterOf(label.getKey()).add(0, 1.3, 0));
            drawItem(graphics, label.getValue().stack(), at.x - 10, at.y - 5, 0.6F);
            drawSmall(graphics, Component.literal("×" + label.getValue().count()), at.x + 4, at.y, 0xFFFFFFFF, false);
        }
        for (TomeScene.Mover mover : state.movers) {
            Vec3 position = mover.at(time);
            if (position != null) {
                Vector3f at = project(matrix, position);
                drawItem(graphics, mover.stack(), at.x - 5, at.y - 5, 0.65F);
            }
        }
        if (state.gui == null) {
            Vector3f hand = project(matrix, scene.handAt(time));
            TomeScene.Click click = scene.clickAt(time);
            if (click != null && !click.onScreen()) {
                if (click.button() < 2) {
                    int radius = 3 + (int) ((time - click.time()) * 16);
                    graphics.renderOutline((int) hand.x - radius, (int) hand.y - radius, radius * 2, radius * 2,
                            click.button() == 1 ? 0xFFB98CFF : 0xFFFF3B4E);
                }
                drawMouse(graphics, (int) hand.x + 12, (int) hand.y - 26, click.button(), time - click.time());
            }
            if (!state.main.isEmpty()) {
                drawItem(graphics, state.main, hand.x - 1, hand.y - 15, 1);
            }
            if (state.sneaking) {
                drawSmall(graphics, Component.translatable("tome.dimensional_logistics.sneak"), hand.x + 8, hand.y + 8, 0xFFFFE08A, false);
            }
        }
        if (state.hud != null && state.gui == null) {
            int middle = viewX() + viewWidth() / 2;
            int y = viewY() + viewHeight() - captionHeight(state) - 16;
            int w = font.width(state.hud) + 10;
            graphics.fill(middle - w / 2, y - 3, middle + w / 2, y + 10, 0xB0100A1C);
            graphics.drawCenteredString(font, state.hud, middle, y, 0xFFE2D4FF);
        }
        pose.popPose();
    }

    private static Vector3f project(Matrix4f matrix, Vec3 point) {
        return matrix.transformPosition(new Vector3f((float) point.x, (float) point.y, (float) point.z));
    }

    private void drawItem(GuiGraphics graphics, ItemStack stack, float x, float y, float scale) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1);
        graphics.renderItem(stack, 0, 0);
        pose.popPose();
    }

    private void drawSmall(GuiGraphics graphics, Component text, float x, float y, int color, boolean centered) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 200);
        pose.scale(0.75F, 0.75F, 1);
        int offset = centered ? -font.width(text) / 2 : 0;
        graphics.drawString(font, text, offset, -4, color, true);
        pose.popPose();
    }

    /** A little mouse with the pressed button lit up, or the wheel with an arrow for scrolling. */
    static void drawMouse(GuiGraphics graphics, int x, int y, int button, double since) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.fill(x, y, x + 9, y + 12, 0xFF2A2A2A);
        graphics.fill(x + 1, y + 1, x + 8, y + 11, 0xFFE8E8E8);
        if (button < 2) {
            boolean right = button == 1;
            graphics.fill(right ? x + 5 : x + 1, y + 1, right ? x + 8 : x + 4, y + 5, right ? 0xFF8A4FD0 : 0xFFFF3B4E);
            graphics.fill(x + 4, y + 1, x + 5, y + 5, 0xFF2A2A2A);
        } else {
            graphics.fill(x + 4, y + 1, x + 5, y + 5, 0xFFFFC23D);
            int arrow = button == 2 ? -1 : 1;
            int base = y + (button == 2 ? -3 : 15) + (int) (arrow * Math.min(3, since * 10));
            graphics.fill(x + 4, base, x + 5, base + 1, 0xFFFFC23D);
            graphics.fill(x + 3, base - arrow, x + 6, base - arrow + 1, 0xFFFFC23D);
        }
        graphics.pose().popPose();
    }

    // Input ---------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int sigil = sigilAt(mouseX, mouseY);
        if (sigil >= 0) {
            select(sigil);
            return true;
        }
        int y = controlsY();
        if (isOver(mouseX, mouseY, viewX(), y, 10)) {
            paused = !paused;
            return true;
        }
        if (isOver(mouseX, mouseY, viewX() + 16, y, 10)) {
            time = 0;
            paused = false;
            return true;
        }
        int barRight = viewX() + viewWidth();
        if (mouseX >= barLeft() - 3 && mouseX <= barRight + 3 && mouseY >= y - 3 && mouseY < y + 12) {
            time = Mth.clamp((mouseX - barLeft()) / (barRight - barLeft()), 0, 1) * scene.length();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        int barRight = viewX() + viewWidth();
        int y = controlsY();
        if (mouseX >= barLeft() - 3 && mouseX <= barRight + 3 && mouseY >= y - 6 && mouseY < y + 15) {
            time = Mth.clamp((mouseX - barLeft()) / (barRight - barLeft()), 0, 1) * scene.length();
            return true;
        }
        if (isInView(mouseX, mouseY)) {
            yaw += (float) dragX * 1.2F;
            pitch = Mth.clamp(pitch + (float) dragY * 1.2F, -10, 85);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isInView(mouseX, mouseY)) {
            zoom = Mth.clamp(zoom * (scrollY > 0 ? 1.1F : 1 / 1.1F), 0.6F, 2.5F);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private boolean isInView(double mouseX, double mouseY) {
        return mouseX >= viewX() && mouseX < viewX() + viewWidth() && mouseY >= viewY() && mouseY < viewY() + viewHeight();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }}
