package dev.locallogistics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;

/**
 * Draws a screen of the mod into a page of the tome, shrunk to fit, with a mouse pointer that works it.
 * The screens get networks that only live on the page, so nothing that happens on them goes anywhere.
 */
final class TomePreview {
    static final int NETWORK_WIDTH = 420;
    static final int NETWORK_HEIGHT = 250;
    static final int FACE_WIDTH = 410;
    static final int FACE_HEIGHT = 222;
    private static final double OPENING = 0.18;

    /** True while a screen draws, so that the tome can ignore tooltips that it hands on. */
    static boolean drawing;

    @Nullable
    private TomeScene.Gui shown;
    @Nullable
    private Screen screen;
    private int windowWidth;
    private int windowHeight;
    private int[] focus;

    void draw(GuiGraphics graphics, TomeScene.State state, TomeScene scene, double time, int x, int y, int width, int height) {
        TomeScene.Gui gui = state.gui;
        double open = Mth.clamp((time - state.guiSince) / OPENING, 0, 1);
        float grow = (float) (0.82 + 0.18 * Mth.smoothstep(open));
        Screen screen = screenFor(gui);
        float scale = (float) Math.min(width * 0.97 / (focus[2] - focus[0]), height * 0.95 / (focus[3] - focus[1])) * grow;
        Vec3 pointer = scene.pointerAt(time);
        int mouseX = windowWidth / 2 + (int) pointer.x;
        int mouseY = windowHeight / 2 + (int) pointer.y;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 950);
        graphics.fill(x, y, x + width, y + height, (int) (open * 0x90) << 24 | 0x0A0614);
        graphics.pose().popPose();
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        graphics.pose().pushPose();
        graphics.pose().translate(x + width / 2F, y + height / 2F, 1000);
        graphics.pose().scale(scale, scale, 1);
        graphics.pose().translate(-(focus[0] + focus[2]) / 2F, -(focus[1] + focus[3]) / 2F, 0);
        drawing = true;
        try {
            screen.render(graphics, mouseX, mouseY, 0);
        } finally {
            drawing = false;
        }
        graphics.flush();
        graphics.pose().translate(0, 0, 1200);
        TomeScene.Click click = scene.clickAt(time);
        if (click != null && click.onScreen()) {
            int radius = 2 + (int) ((time - click.time()) * 14);
            graphics.renderOutline(mouseX - radius, mouseY - radius, radius * 2, radius * 2, click.button() == 1 ? 0xFFB98CFF : 0xFFFFFFFF);
        }
        drawPointer(graphics, mouseX, mouseY);
        graphics.pose().popPose();
    }

    private Screen screenFor(TomeScene.Gui gui) {
        if (gui == shown && screen != null) {
            return screen;
        }
        shown = gui;
        Minecraft minecraft = Minecraft.getInstance();
        {
            if (gui instanceof TomeScene.NetworkGui network) {
                windowWidth = NETWORK_WIDTH;
                windowHeight = NETWORK_HEIGHT;
                focus = new int[]{0, 0, windowWidth, windowHeight};
                NetworkScreen networkScreen = new NetworkScreen(network.handle());
                networkScreen.init(minecraft, windowWidth, windowHeight);
                screen = networkScreen;
            } else if (gui instanceof TomeScene.FaceGui face) {
                screen = faceScreen(face);
                focus = face.focus();
            } else if (gui instanceof TomeScene.EntryGui entry) {
                FaceScreen parent = faceScreen(entry.face());
                var node = entry.face().handle().config().node(entry.face().node());
                var list = node.rules(entry.face().face()).list(entry.send());
                EntryScreen entryScreen = new EntryScreen(parent, entry.face().face(), entry.send(), entry.index(), list.get(entry.index()));
                entryScreen.init(minecraft, windowWidth, windowHeight);
                if (entry.mode() != null) {
                    entryScreen.previewMode(entry.mode());
                }
                entryScreen.previewAmount(entry.amount());
                // The face screen stays behind, dimmed, as it does in the game.
                screen = new Screen(entryScreen.getTitle()) {
                    @Override
                    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                        parent.render(graphics, -100, -100, partialTick);
                        graphics.flush();
                        graphics.pose().pushPose();
                        graphics.pose().translate(0, 0, 300);
                        entryScreen.render(graphics, mouseX, mouseY, partialTick);
                        graphics.pose().popPose();
                    }
                };
                focus = new int[]{(windowWidth - EntryScreen.WIDTH) / 2 - 10, (windowHeight - EntryScreen.HEIGHT) / 2 - 10,
                        (windowWidth + EntryScreen.WIDTH) / 2 + 10, (windowHeight + EntryScreen.HEIGHT) / 2 + 10};
            }
        }
        return screen;
    }

    private FaceScreen faceScreen(TomeScene.FaceGui face) {
        windowWidth = FACE_WIDTH;
        windowHeight = FACE_HEIGHT;
        FaceScreen faceScreen = new FaceScreen(face.handle(), face.node(), null);
        faceScreen.init(Minecraft.getInstance(), windowWidth, windowHeight);
        faceScreen.preview(face.face(), face.addToSend(), face.inventory());
        return faceScreen;
    }

    /** The arrow of the game's own pointer, drawn line by line. */
    private static void drawPointer(GuiGraphics graphics, int x, int y) {
        int[] widths = {1, 2, 3, 4, 5, 6, 7, 8, 5, 2, 1};
        for (int row = 0; row < widths.length; row++) {
            graphics.fill(x - 1, y + row - 1, x + widths[row] + 1, y + row + 1, 0xFF000000);
        }
        for (int row = 0; row < widths.length - 1; row++) {
            graphics.fill(x, y + row, x + widths[row] - (row < 8 ? 1 : 0), y + row + 1, 0xFFFFFFFF);
        }
    }
}
