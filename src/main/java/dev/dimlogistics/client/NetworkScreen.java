package dev.dimlogistics.client;

import dev.dimlogistics.logic.Node;
import dev.dimlogistics.logic.Sharing;
import dev.dimlogistics.transfer.Flow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** The screen of a placed icosahedron: the bound places in 3D, how it shares, and what flows each second. */
public class NetworkScreen extends Screen {
    private static final int SIDE = 196;
    private static final int ROW = 21;

    private final NetworkHandle handle;
    private final WorldView view;
    private final List<Ui.Flat> sharingButtons = new ArrayList<>();
    private Ui.Flat enableButton;
    private double flowScroll;
    private double nodeScroll;
    private boolean dragging;
    private long opened = System.nanoTime();

    public NetworkScreen(NetworkHandle handle) {
        super(Component.translatable("screen.dimensional_logistics.network"));
        this.handle = handle;
        this.view = new WorldView(handle);
    }

    public static void open(BlockPos pos) {
        Minecraft.getInstance().setScreen(new NetworkScreen(NetworkHandle.live(pos)));
    }

    public NetworkHandle handle() {
        return handle;
    }

    public WorldView view() {
        return view;
    }

    private int sideX() {
        return width - SIDE - 8;
    }

    @Override
    protected void init() {
        view.setBounds(8, 22, sideX() - 16, height - 34);
        enableButton = addRenderableWidget(new Ui.Flat(sideX() - 92, 4, 84, 14, Component.empty(), () -> handle.setEnabled(!handle.config().enabled())));
        enableButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.dimensional_logistics.enable_hint")));
        sharingButtons.clear();
        int buttonWidth = (SIDE - 16) / 3;
        Sharing[] values = Sharing.values();
        for (int i = 0; i < values.length; i++) {
            Sharing sharing = values[i];
            Ui.Flat button = new Ui.Flat(sideX() + 6 + i * (buttonWidth + 2), 34, buttonWidth, 16,
                    Component.translatable(sharing.translationKey()), () -> handle.setSharing(sharing));
            button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(sharing.translationKey() + ".tooltip")));
            sharingButtons.add(addRenderableWidget(button));
        }
    }

    @Override
    public void tick() {
        if (!handle.valid()) {
            onClose();
        }
    }

    /** Drawn by render itself, before everything else; Screen.render would otherwise draw it over the page. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, Ui.BACKGROUND);
        Sharing sharing = handle.config().sharing();
        for (int i = 0; i < sharingButtons.size(); i++) {
            sharingButtons.get(i).selected = Sharing.values()[i] == sharing;
        }
        boolean on = handle.config().enabled();
        enableButton.setMessage(Component.translatable(on ? "screen.dimensional_logistics.enabled" : "screen.dimensional_logistics.disabled"));
        enableButton.selected = on;
        BlockPos hub = handle.hub();
        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.network.title", hub.getX(), hub.getY(), hub.getZ(),
                handle.config().nodes().size()), 8, 8, Ui.TEXT, false);
        Ui.panel(graphics, 7, 21, sideX() - 14, height - 32);
        double time = (System.nanoTime() - opened) / 1.0E9;
        view.render(graphics, mouseX, mouseY, time);
        graphics.drawString(font, Ui.trim(font, Component.translatable("screen.dimensional_logistics.network.hint").getString(), sideX() - 28), 12, height - 22,
                Ui.MUTED, false);
        drawSide(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (view.hovered != null && view.isInside(mouseX, mouseY)) {
            // The 3D view leaves its depth behind; without clearing it the blocks would cover the tooltip.
            graphics.flush();
            com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            graphics.renderTooltip(font, nodeTooltip(view.hovered), java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private List<Component> nodeTooltip(Node node) {
        List<Component> lines = new ArrayList<>();
        lines.add(Labels.name(node, handle::state));
        lines.add(Component.translatable("kind.dimensional_logistics." + node.selection().kind().getSerializedName(), node.selection().size())
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        if (!node.selection().inRange(handle.hub(), dev.dimlogistics.Config.range())) {
            lines.add(Component.translatable("screen.dimensional_logistics.out_of_range", dev.dimlogistics.Config.range())
                    .withStyle(net.minecraft.ChatFormatting.RED));
        }
        lines.add(Component.translatable("screen.dimensional_logistics.click_to_edit").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        return lines;
    }

    private void drawSide(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = sideX();
        Ui.panel(graphics, x, 8, SIDE, height - 16);
        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.sharing"), x + 6, 22, Ui.MUTED, false);

        // What flows, the most first.
        int flowTop = 58;
        int flowBottom = flowTop + (height - 16 - 58) / 2;
        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.flows"), x + 6, flowTop, Ui.MUTED, false);
        List<Flow> flows = new ArrayList<>(handle.flows());
        flows.sort(Comparator.comparingDouble(Flow::weight).reversed());
        Ui.scissor(graphics, x + 1, flowTop + 11, x + SIDE - 1, flowBottom);
        int rowY = flowTop + 12 - (int) flowScroll;
        Flow overFlow = null;
        if (flows.isEmpty()) {
            graphics.drawString(font, Component.translatable("screen.dimensional_logistics.no_flows"), x + 8, rowY + 4, Ui.MUTED, false);
        }
        for (Flow flow : flows) {
            if (rowY > flowTop - ROW && rowY < flowBottom) {
                boolean over = mouseX >= x + 2 && mouseX < x + SIDE - 2 && mouseY >= rowY && mouseY < rowY + ROW - 1
                        && mouseY >= flowTop + 11 && mouseY < flowBottom;
                if (over) {
                    overFlow = flow;
                }
                if (over || flowLit(flow)) {
                    graphics.fill(x + 2, rowY - 1, x + SIDE - 2, rowY + ROW - 2, Ui.PANEL_LIGHT);
                }
                drawFlow(graphics, flow, x + 4, rowY);
            }
            rowY += ROW;
        }
        graphics.disableScissor();
        view.focusFlow = overFlow;

        // The bound places; a click opens one.
        int nodeTop = flowBottom + 4;
        graphics.fill(x + 4, nodeTop - 3, x + SIDE - 4, nodeTop - 2, Ui.BORDER);
        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.places"), x + 6, nodeTop, Ui.MUTED, false);
        Ui.scissor(graphics, x + 1, nodeTop + 11, x + SIDE - 1, height - 9);
        int y = nodeTop + 12 - (int) nodeScroll;
        Node overNode = null;
        for (Node node : handle.config().nodes()) {
            boolean over = mouseX >= x + 4 && mouseX < x + SIDE - 4 && mouseY >= y && mouseY < y + 12 && mouseY >= nodeTop + 11;
            boolean overRemove = over && mouseX >= x + SIDE - 16;
            if (over) {
                overNode = node;
            }
            if (over || node == view.hovered || node == view.hoveredLine || (view.focusFlow != null && view.focusFlow.touches(node.id()))) {
                graphics.fill(x + 4, y - 1, x + SIDE - 4, y + 11, Ui.PANEL_LIGHT);
            }
            boolean inRange = node.selection().inRange(handle.hub(), dev.dimlogistics.Config.range());
            graphics.drawString(font, Ui.trim(font, Labels.name(node, handle::state).getString(), SIDE - 30), x + 8, y + 1,
                    inRange ? Ui.TEXT : Ui.DANGER, false);
            graphics.drawString(font, "×", x + SIDE - 13, y + 1, overRemove ? Ui.DANGER : Ui.MUTED, false);
            y += 12;
        }
        graphics.disableScissor();
        view.listHovered = overNode;
    }

    /** A flow row lights up with a place it starts or ends at that is pointed at, in the view or the list. */
    private boolean flowLit(Flow flow) {
        return view.hovered != null && flow.touches(view.hovered.id())
                || view.hoveredLine != null && flow.touches(view.hoveredLine.id())
                || view.listHovered != null && flow.touches(view.listHovered.id());
    }

    private void drawFlow(GuiGraphics graphics, Flow flow, int x, int y) {
        net.minecraft.resources.ResourceLocation fluidId = flow.resource() == dev.dimlogistics.logic.Resource.FLUID
                ? net.minecraft.resources.ResourceLocation.tryParse(flow.id()) : null;
        if (fluidId != null && net.minecraft.core.registries.BuiltInRegistries.FLUID.containsKey(fluidId)) {
            Labels.drawFluid(graphics, net.minecraft.core.registries.BuiltInRegistries.FLUID.get(fluidId), x, y + 1);
        } else if (!flow.icon().isEmpty()) {
            graphics.renderItem(flow.icon(), x, y + 1);
        } else {
            graphics.fill(x + 3, y + 4, x + 13, y + 14, flow.resource().color);
        }
        String name = Ui.trim(font, Labels.flowName(flow).getString(), 100);
        graphics.drawString(font, name, x + 19, y + 1, Ui.TEXT, false);
        String rate = Labels.amount(flow.resource(), flow.perSecond()).getString() + "/s";
        graphics.drawString(font, rate, x + SIDE - 10 - font.width(rate), y + 1, flow.resource().color, false);
        String route = placeName(flow.from()) + " → " + placeName(flow.to());
        graphics.drawString(font, Ui.trim(font, route, SIDE - 28), x + 19, y + 10, Ui.MUTED, false);
    }

    private String placeName(int id) {
        if (id < 0) {
            return Component.translatable("label.dimensional_logistics.other_network").getString();
        }
        Node node = handle.config().node(id);
        return node == null ? "?" : Labels.name(node, handle::state).getString();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        int x = sideX();
        int nodeTop = 58 + (height - 16 - 58) / 2 + 4;
        if (mouseX >= x + 4 && mouseX < x + SIDE - 4 && mouseY >= nodeTop + 11 && mouseY < height - 9) {
            int index = (int) ((mouseY - nodeTop - 12 + nodeScroll) / 12);
            List<Node> nodes = handle.config().nodes();
            if (index >= 0 && index < nodes.size()) {
                if (mouseX >= x + SIDE - 16) {
                    handle.removeNode(nodes.get(index).id());
                } else {
                    openFaces(nodes.get(index));
                }
                return true;
            }
        }
        if (view.isInside(mouseX, mouseY)) {
            dragging = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && !dragging && view.isInside(mouseX, mouseY)) {
            Node node = view.nodeAt(mouseX, mouseY);
            if (node != null) {
                openFaces(node);
                return true;
            }
        }
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    public void openFaces(Node node) {
        minecraft.setScreen(new FaceScreen(handle, node.id(), this));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (view.isInside(mouseX, mouseY) || dragging) {
            if (Math.abs(dragX) + Math.abs(dragY) > 0.5) {
                dragging = true;
            }
            view.drag(button, dragX, dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (view.isInside(mouseX, mouseY)) {
            view.scroll(scrollY);
            return true;
        }
        int nodeTop = 58 + (height - 16 - 58) / 2 + 4;
        if (mouseX >= sideX()) {
            if (mouseY < nodeTop) {
                flowScroll = Math.clamp(flowScroll - scrollY * ROW, 0, Math.max(0, handle.flows().size() * ROW - (nodeTop - 74)));
            } else {
                nodeScroll = Math.clamp(nodeScroll - scrollY * 12, 0, Math.max(0, handle.config().nodes().size() * 12 - (height - nodeTop - 24)));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
