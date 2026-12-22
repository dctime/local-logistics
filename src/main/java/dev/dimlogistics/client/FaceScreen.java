package dev.dimlogistics.client;

import dev.dimlogistics.compat.ChemicalCompat;
import dev.dimlogistics.compat.Mods;
import dev.dimlogistics.logic.Entry;
import dev.dimlogistics.logic.Face;
import dev.dimlogistics.logic.FaceRules;
import dev.dimlogistics.logic.Matcher;
import dev.dimlogistics.logic.Node;
import dev.dimlogistics.logic.Resource;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * What each face of a bound place sends and receives. Things are added from the hand, from JEI,
 * by name, or with the buttons for whole kinds; a right-click on an entry opens its own window.
 */
public class FaceScreen extends Screen {
    public static final int WIDTH = 372;
    public static final int HEIGHT = 214;
    private static final int COLUMNS = 14;
    private static final int ROWS = 2;
    private static final int CELL = 18;

    private final NetworkHandle handle;
    private final int nodeId;
    private final Screen parent;
    private Face face;
    private boolean addToSend = true;
    private final int[] scroll = new int[2];
    private EditBox nameBox;
    private EditBox addBox;
    private final List<Ui.Flat> faceButtons = new ArrayList<>();
    private int left;
    private int top;
    /** Set for the tome, which shows a made-up list of things to add, the way JEI stands next to the screen. */
    @Nullable
    private List<ItemStack> inventory;

    public FaceScreen(NetworkHandle handle, int nodeId, Screen parent) {
        super(Component.translatable("screen.dimensional_logistics.faces"));
        this.handle = handle;
        this.nodeId = nodeId;
        this.parent = parent;
        Node node = node();
        this.face = node != null && node.isLink() ? Face.LINK : Face.UP;
    }

    /** How the tome shows this screen: which face is open, which list things go to, and what is carried. */
    public FaceScreen preview(Face face, boolean addToSend, List<ItemStack> inventory) {
        this.face = face;
        this.addToSend = addToSend;
        this.inventory = inventory;
        return this;
    }

    private ItemStack inventoryItem(int slot) {
        if (inventory != null) {
            return slot < inventory.size() ? inventory.get(slot) : ItemStack.EMPTY;
        }
        return ItemStack.EMPTY;
    }

    @Nullable
    public Node node() {
        return handle.config().node(nodeId);
    }

    public int left() {
        return left;
    }

    public int top() {
        return top;
    }

    private List<Face> faces() {
        Node node = node();
        return node != null && node.isLink() ? List.of(Face.LINK) : List.of(Face.BLOCK_FACES);
    }

    @Override
    protected void init() {
        Labels.clearTagIcons();
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        Node node = node();
        nameBox = new EditBox(font, left + 8, top + 7, 150, 14, Component.translatable("screen.dimensional_logistics.name"));
        nameBox.setMaxLength(Node.MAX_NAME);
        nameBox.setHint(Component.translatable("screen.dimensional_logistics.name_hint").withStyle(ChatFormatting.DARK_GRAY));
        nameBox.setValue(node == null ? "" : node.name());
        nameBox.setResponder(text -> {
            Node current = node();
            if (current != null && !current.name().equals(text.trim())) {
                handle.editNode(current.withName(text.trim()));
            }
        });
        addRenderableWidget(nameBox);
        addRenderableWidget(new Ui.Flat(left + WIDTH - 58, top + 6, 50, 16, Component.translatable("gui.back"), this::onClose));

        faceButtons.clear();
        List<Face> faces = faces();
        for (int i = 0; i < faces.size(); i++) {
            Face each = faces.get(i);
            Ui.Flat button = new Ui.Flat(left + 8, top + 30 + i * 20, 78, 18, Component.translatable(each.translationKey()), () -> face = each);
            button.setTooltip(Tooltip.create(Component.translatable(each.translationKey() + ".tooltip")));
            faceButtons.add(addRenderableWidget(button));
        }

        int x = left + 94;
        int y = top + 172;
        for (Matcher.Type type : new Matcher.Type[]{Matcher.Type.ANY_ITEM, Matcher.Type.ANY_FLUID, Matcher.Type.ENERGY,
                Matcher.Type.ANY_CHEMICAL, Matcher.Type.SOURCE}) {
            if (!type.resource.available()) {
                continue;
            }
            Ui.Flat button = new Ui.Flat(x, y, 52, 14, Component.translatable("matcher.dimensional_logistics." + type.getSerializedName()),
                    () -> add(addToSend, Matcher.of(type)));
            button.setTooltip(Tooltip.create(Component.translatable("screen.dimensional_logistics.add_kind")));
            addRenderableWidget(button);
            x += 54;
        }
        addBox = new EditBox(font, left + 94, top + 190, 200, 14, Component.translatable("screen.dimensional_logistics.add_by_name"));
        addBox.setMaxLength(128);
        addBox.setHint(Component.translatable("screen.dimensional_logistics.add_hint").withStyle(ChatFormatting.DARK_GRAY));
        addRenderableWidget(addBox);
        Ui.Flat held = new Ui.Flat(left + 298, top + 190, 66, 14, Component.translatable("screen.dimensional_logistics.held"), this::addHeld);
        held.setTooltip(Tooltip.create(Component.translatable("screen.dimensional_logistics.held_hint")));
        addRenderableWidget(held);
    }

    /** The item in hand, or in the other hand while the icosahedron is held; with shift, with its data. */
    private void addHeld() {
        if (minecraft.player == null) {
            return;
        }
        ItemStack stack = minecraft.player.getMainHandItem();
        if (stack.isEmpty() || stack.is(dev.dimlogistics.DimensionalLogistics.ICOSAHEDRON_ITEM.get())) {
            stack = minecraft.player.getOffhandItem();
        }
        if (stack.isEmpty() || stack.is(dev.dimlogistics.DimensionalLogistics.ICOSAHEDRON_ITEM.get())) {
            return;
        }
        add(addToSend, hasShiftDown() ? Matcher.nbt(stack) : Matcher.item(stack));
    }

    @Override
    public void tick() {
        if (!handle.valid() || node() == null) {
            minecraft.setScreen(parent);
        }
    }

    /** Drawn by render itself, before everything else; Screen.render would otherwise draw it over the page. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xC8050508);
        Node node = node();
        if (node == null) {
            return;
        }
        Ui.panel(graphics, left, top, WIDTH, HEIGHT);
        graphics.drawString(font, Ui.trim(font, Labels.name(node, handle::state).getString(), 140), left + 164, top + 10, Ui.MUTED, false);
        List<Face> faces = faces();
        for (int i = 0; i < faceButtons.size(); i++) {
            faceButtons.get(i).selected = faces.get(i) == face;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        for (int i = 0; i < faces.size(); i++) {
            FaceRules rules = node.rules(faces.get(i));
            if (!rules.isEmpty()) {
                String count = rules.send().size() + "/" + rules.receive().size();
                Ui.small(graphics, count, left + 84 - font.width(count) * 0.6F, top + 31 + i * 20, Ui.ACCENT, false);
            }
        }

        FaceRules rules = node.rules(face);
        Entry hovered = null;
        boolean hoveredSend = false;
        for (int list = 0; list < 2; list++) {
            boolean send = list == 0;
            Rect2i area = listArea(send);
            int color = send ? Ui.SEND : Ui.RECEIVE;
            int headerY = area.getY() - 12;
            graphics.drawString(font, Component.translatable(send ? "screen.dimensional_logistics.send" : "screen.dimensional_logistics.receive"),
                    area.getX(), headerY, color, false);
            Component hint = Component.translatable(send ? "screen.dimensional_logistics.send_hint" : "screen.dimensional_logistics.receive_hint");
            int labelWidth = font.width(Component.translatable(send ? "screen.dimensional_logistics.send" : "screen.dimensional_logistics.receive"));
            graphics.drawString(font, Ui.trim(font, hint.getString(), area.getWidth() - labelWidth - 50), area.getX() + labelWidth + 8, headerY,
                    Ui.MUTED, false);
            graphics.fill(area.getX() - 1, area.getY() - 1, area.getX() + area.getWidth() + 1, area.getY() + area.getHeight() + 1,
                    addToSend == send ? color : Ui.BORDER);
            graphics.fill(area.getX(), area.getY(), area.getX() + area.getWidth(), area.getY() + area.getHeight(), 0xFF101016);
            List<Entry> entries = rules.list(send);
            for (int slot = 0; slot < COLUMNS * ROWS; slot++) {
                int index = slot + scroll[list] * COLUMNS;
                int x = area.getX() + (slot % COLUMNS) * CELL;
                int y = area.getY() + (slot / COLUMNS) * CELL;
                graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0xFF1A1A23);
                if (index >= entries.size()) {
                    continue;
                }
                Entry entry = entries.get(index);
                drawEntry(graphics, entry, send, x + 1, y + 1);
                if (mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL) {
                    graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0x40FFFFFF);
                    hovered = entry;
                    hoveredSend = send;
                }
            }
            int pages = (entries.size() + COLUMNS - 1) / COLUMNS;
            if (pages > ROWS) {
                String more = (scroll[list] + 1) + "/" + (pages - ROWS + 1);
                Ui.small(graphics, more, area.getX() + area.getWidth() - font.width(more) * 0.6F, headerY + 2, Ui.MUTED, false);
            }
        }

        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.add_to",
                Component.translatable(addToSend ? "screen.dimensional_logistics.send" : "screen.dimensional_logistics.receive")
                        .withColor(addToSend ? Ui.SEND : Ui.RECEIVE)), left + 94, top + 160, Ui.MUTED, false);
        ItemStack hoveredStack = inventory == null ? ItemStack.EMPTY : drawPreviewList(graphics, mouseX, mouseY);

        if (hovered != null) {
            graphics.renderComponentTooltip(font, entryTooltip(hovered, hoveredSend), mouseX, mouseY);
        } else if (!hoveredStack.isEmpty()) {
            graphics.renderComponentTooltip(font, getTooltipFromItem(minecraft, hoveredStack), mouseX, mouseY);
        }
    }

    private void drawEntry(GuiGraphics graphics, Entry entry, boolean send, int x, int y) {
        Matcher matcher = entry.matcher();
        Labels.drawIcon(graphics, matcher, x, y);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        switch (matcher.type()) {
            case ITEM_TAG, FLUID_TAG -> Ui.small(graphics, "#", x, y, 0xFFFFE27A, true);
            case ITEM_NBT -> Ui.small(graphics, "NBT", x, y, 0xFF7DFFB0, true);
            case ANY_ITEM, ANY_FLUID, ANY_CHEMICAL -> Ui.small(graphics, "*", x, y, 0xFFFFFFFF, true);
            default -> {
            }
        }
        if (!entry.slots().isEmpty()) {
            Ui.small(graphics, "S", x + 13, y, 0xFF7FD4FF, true);
        }
        // Always shown: what is kept back on the send side (0 by default), what is filled up to on the receive side (∞ by default).
        // Receive shows ∞ by default; send shows nothing while it keeps nothing back.
        String text = send ? (entry.amount() > 0 ? Labels.number(entry.amount()) : "") : entry.unlimited() ? "∞" : Labels.number(entry.amount());
        if (!text.isEmpty()) {
            float width = font.width(text) * 0.6F;
            Ui.small(graphics, text, x + 16 - width, y + 11, send ? 0xFFFFC27A : 0xFF9FE6FF, true);
        }
        graphics.pose().popPose();
    }

    private List<Component> entryTooltip(Entry entry, boolean send) {
        List<Component> lines = new ArrayList<>();
        lines.add(entry.matcher().describe());
        Resource resource = entry.matcher().resource();
        if (send) {
            lines.add(entry.amount() == 0 ? Component.translatable("screen.dimensional_logistics.keep_none").withStyle(ChatFormatting.GRAY)
                    : Component.translatable("screen.dimensional_logistics.keep", Labels.amount(resource, entry.amount()))
                    .withStyle(ChatFormatting.GOLD));
        } else {
            lines.add(entry.unlimited() ? Component.translatable("screen.dimensional_logistics.fill_none").withStyle(ChatFormatting.GRAY)
                    : Component.translatable("screen.dimensional_logistics.fill", Labels.amount(resource, entry.amount()))
                    .withStyle(ChatFormatting.AQUA));
        }
        if (!entry.slots().isEmpty()) {
            lines.add(Component.translatable("screen.dimensional_logistics.slots", Entry.formatSlots(entry.slots())).withStyle(ChatFormatting.BLUE));
        }
        lines.add(Component.translatable("screen.dimensional_logistics.entry_hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    /** Where the tome's made-up list stands: a column right of the screen. */
    private int previewX() {
        return left + WIDTH + 6;
    }

    private ItemStack drawPreviewList(GuiGraphics graphics, int mouseX, int mouseY) {
        ItemStack hovered = ItemStack.EMPTY;
        int x0 = previewX();
        int y0 = top + 30;
        graphics.fill(x0 - 2, y0 - 2, x0 + CELL + 2, y0 + inventory.size() * CELL + 2, 0xE0101018);
        for (int i = 0; i < inventory.size(); i++) {
            int x = x0;
            int y = y0 + i * CELL;
            graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0xFF1A1A23);
            ItemStack stack = inventoryItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            graphics.renderItem(stack, x + 1, y + 1);
            if (mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL) {
                graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0x40FFFFFF);
                hovered = stack;
            }
        }
        return hovered;
    }

    /** Where the send or receive list is; JEI drops land here too. */
    public Rect2i listArea(boolean send) {
        return new Rect2i(left + 94, top + (send ? 42 : 108), COLUMNS * CELL, ROWS * CELL);
    }

    public void add(boolean send, Matcher matcher) {
        Node node = node();
        if (node == null || !matcher.resource().available()) {
            return;
        }
        FaceRules rules = node.rules(face);
        List<Entry> entries = new ArrayList<>(rules.list(send));
        if (entries.size() >= FaceRules.MAX_ENTRIES || entries.stream().anyMatch(entry -> entry.matcher().equals(matcher))) {
            return;
        }
        entries.add(Entry.of(matcher, send));
        handle.editNode(node.withRules(face, rules.with(send, entries)));
        int list = send ? 0 : 1;
        scroll[list] = Math.max(0, (entries.size() - 1) / COLUMNS - ROWS + 1);
    }

    /** Puts a changed entry in place of the one at index; null takes it out. */
    public void replace(Face at, boolean send, int index, @Nullable Entry entry) {
        Node node = node();
        if (node == null) {
            return;
        }
        FaceRules rules = node.rules(at);
        List<Entry> entries = new ArrayList<>(rules.list(send));
        if (index < 0 || index >= entries.size()) {
            return;
        }
        if (entry == null) {
            entries.remove(index);
        } else {
            entries.set(index, entry);
        }
        handle.editNode(node.withRules(at, rules.with(send, entries)));
    }

    @Nullable
    private int[] entryAt(double mouseX, double mouseY) {
        for (int list = 0; list < 2; list++) {
            Rect2i area = listArea(list == 0);
            if (area.contains((int) mouseX, (int) mouseY)) {
                int column = ((int) mouseX - area.getX()) / CELL;
                int row = ((int) mouseY - area.getY()) / CELL;
                return new int[]{list, column + (row + scroll[list]) * COLUMNS};
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        Node node = node();
        if (node == null) {
            return false;
        }
        int[] at = entryAt(mouseX, mouseY);
        if (at != null) {
            boolean send = at[0] == 0;
            addToSend = send;
            List<Entry> entries = node.rules(face).list(send);
            if (at[1] < entries.size()) {
                if (button == 1) {
                    minecraft.setScreen(new EntryScreen(this, face, send, at[1], entries.get(at[1])));
                } else if (hasShiftDown()) {
                    replace(face, send, at[1], null);
                }
            }
            return true;
        }
        int x0 = previewX();
        int y0 = top + 30;
        if (inventory != null && mouseX >= x0 && mouseX < x0 + CELL && mouseY >= y0 && mouseY < y0 + inventory.size() * CELL) {
            int i = ((int) mouseY - y0) / CELL;
            ItemStack stack = inventoryItem(i);
            if (!stack.isEmpty()) {
                boolean send = button == 1 ? !addToSend : addToSend;
                add(send, hasShiftDown() ? Matcher.nbt(stack) : Matcher.item(stack));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        Node node = node();
        for (int list = 0; list < 2 && node != null; list++) {
            Rect2i area = listArea(list == 0);
            if (area.contains((int) mouseX, (int) mouseY)) {
                int rows = (node.rules(face).list(list == 0).size() + COLUMNS - 1) / COLUMNS;
                scroll[list] = Math.clamp(scroll[list] - (int) Math.signum(scrollY), 0, Math.max(0, rows - ROWS));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (addBox.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            Matcher matcher = parse(addBox.getValue().trim());
            if (matcher != null) {
                add(addToSend, matcher);
                addBox.setValue("");
                addBox.setTextColor(0xFFE0E0E0);
            } else {
                addBox.setTextColor(Ui.DANGER);
            }
            return true;
        }
        if ((nameBox.isFocused() || addBox.isFocused()) && key != GLFW.GLFW_KEY_ESCAPE) {
            addBox.setTextColor(0xFFE0E0E0);
            return super.keyPressed(key, scanCode, modifiers);
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            addToSend = !addToSend;
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** minecraft:iron_ingot, #c:ingots, water, a chemical's name; what it is decides the kind. */
    @Nullable
    public static Matcher parse(String text) {
        if (text.isEmpty()) {
            return null;
        }
        boolean tag = text.startsWith("#");
        ResourceLocation id = ResourceLocation.tryParse(tag ? text.substring(1) : text);
        if (id == null) {
            return null;
        }
        if (tag) {
            TagKey<net.minecraft.world.item.Item> items = TagKey.create(Registries.ITEM, id);
            var holders = BuiltInRegistries.ITEM.getTag(items);
            if (holders.isPresent() && holders.get().size() > 0) {
                return Matcher.itemTag(id, new ItemStack(holders.get().get(0)));
            }
            var fluids = BuiltInRegistries.FLUID.getTag(TagKey.create(Registries.FLUID, id));
            if (fluids.isPresent() && fluids.get().size() > 0) {
                return Matcher.fluidTag(id);
            }
            return null;
        }
        if (BuiltInRegistries.ITEM.containsKey(id) && BuiltInRegistries.ITEM.get(id) != Items.AIR) {
            return Matcher.item(new ItemStack(BuiltInRegistries.ITEM.get(id)));
        }
        if (BuiltInRegistries.FLUID.containsKey(id)) {
            return Matcher.fluid(BuiltInRegistries.FLUID.get(id));
        }
        if (Mods.MEKANISM && ChemicalCompat.exists(id)) {
            return Matcher.chemical(id);
        }
        return null;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
