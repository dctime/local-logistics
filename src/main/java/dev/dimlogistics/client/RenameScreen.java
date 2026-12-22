package dev.dimlogistics.client;

import dev.dimlogistics.logic.Node;
import dev.dimlogistics.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** A small box for the name of a bound place, opened with shift and right-click on it. */
public class RenameScreen extends Screen {
    private static final int WIDTH = 220;
    private static final int HEIGHT = 86;
    private final Node node;
    private final Component shown;
    private EditBox box;

    public RenameScreen(Node node, Component shown) {
        super(Component.translatable("screen.dimensional_logistics.rename"));
        this.node = node;
        this.shown = shown;
    }

    private int left() {
        return (width - WIDTH) / 2;
    }

    private int top() {
        return (height - HEIGHT) / 2;
    }

    @Override
    protected void init() {
        box = new EditBox(font, left() + 10, top() + 26, WIDTH - 20, 16, title);
        box.setMaxLength(Node.MAX_NAME);
        box.setValue(node.name());
        box.setHint(shown.copy().withStyle(ChatFormatting.DARK_GRAY));
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(new Ui.Flat(left() + WIDTH - 110, top() + 62, 48, 16, Component.translatable("gui.cancel"), this::onClose));
        addRenderableWidget(new Ui.Flat(left() + WIDTH - 58, top() + 62, 48, 16, Component.translatable("gui.done"), this::save));
    }

    private void save() {
        ModNetwork.send(new ModNetwork.RenamePayload(node.id(), box.getValue()));
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x80050508);
        Ui.panel(graphics, left(), top(), WIDTH, HEIGHT);
        graphics.drawString(font, title, left() + 10, top() + 10, Ui.TEXT, false);
        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.rename_hint"), left() + 10, top() + 47, Ui.MUTED, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
