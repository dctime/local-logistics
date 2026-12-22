package dev.locallogistics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** The plain dark look of the screens. */
public final class Ui {
    public static final int BACKGROUND = 0xF20E0E13;
    public static final int PANEL = 0xFF17171F;
    public static final int PANEL_LIGHT = 0xFF20202A;
    public static final int BORDER = 0xFF2F2F3C;
    public static final int TEXT = 0xFFE6E6F0;
    public static final int MUTED = 0xFF8C8CA3;
    public static final int ACCENT = 0xFFB98CFF;
    public static final int SEND = 0xFFFF9A3D;
    public static final int RECEIVE = 0xFF3DC8FF;
    public static final int DANGER = 0xFFFF5A5A;

    private Ui() {}

    /** A scissor in the coordinates of the current pose, so that screens can be drawn shrunk into the tome. */
    public static void scissor(GuiGraphics graphics, int x1, int y1, int x2, int y2) {
        org.joml.Matrix4f matrix = graphics.pose().last().pose();
        org.joml.Vector3f a = matrix.transformPosition(new org.joml.Vector3f(x1, y1, 0));
        org.joml.Vector3f b = matrix.transformPosition(new org.joml.Vector3f(x2, y2, 0));
        graphics.enableScissor((int) Math.floor(Math.min(a.x, b.x)), (int) Math.floor(Math.min(a.y, b.y)),
                (int) Math.ceil(Math.max(a.x, b.x)), (int) Math.ceil(Math.max(a.y, b.y)));
    }

    public static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, PANEL);
    }

    public static void frame(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + 1, color);
        graphics.fill(x, y + height - 1, x + width, y + height, color);
        graphics.fill(x, y, x + 1, y + height, color);
        graphics.fill(x + width - 1, y, x + width, y + height, color);
    }

    /** Text made smaller, for numbers on entries and the like. */
    public static void small(GuiGraphics graphics, String text, float x, float y, int color, boolean shadow) {
        Font font = Minecraft.getInstance().font;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(0.6F, 0.6F, 1);
        graphics.drawString(font, text, 0, 0, color, shadow);
        graphics.pose().popPose();
    }

    public static String trim(Font font, String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }

    /** A flat button; selected ones are lit. */
    public static class Flat extends AbstractButton {
        private final Runnable action;
        public boolean selected;
        public int color = ACCENT;

        public Flat(int x, int y, int width, int height, Component message, Runnable action) {
            super(x, y, width, height, message);
            this.action = action;
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            boolean lit = selected || isHoveredOrFocused();
            graphics.fill(x, y, x + width, y + height, selected ? 0xFF2C2240 : lit ? PANEL_LIGHT : PANEL);
            frame(graphics, x, y, width, height, selected ? color : lit ? 0xFF4A4A5C : BORDER);
            Font font = Minecraft.getInstance().font;
            String text = trim(font, getMessage().getString(), width - 4);
            graphics.drawString(font, text, x + (width - font.width(text)) / 2, y + (height - 8) / 2,
                    active ? (selected ? 0xFFFFFFFF : TEXT) : MUTED, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
