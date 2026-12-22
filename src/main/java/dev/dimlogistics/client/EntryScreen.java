package dev.dimlogistics.client;

import dev.dimlogistics.DimensionalLogistics;
import dev.dimlogistics.logic.Condition;
import dev.dimlogistics.logic.Entry;
import dev.dimlogistics.logic.Face;
import dev.dimlogistics.logic.Matcher;
import dev.dimlogistics.logic.Resource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.lwjgl.glfw.GLFW;

/**
 * One entry on its own: how much is kept back or filled up to; whether it is one item, the item with conditions
 * on its data, or a tag shared by several things dropped in; and which slots it may use.
 */
public class EntryScreen extends Screen {
    public static final int WIDTH = 260;
    public static final int HEIGHT = 214;
    private static final int SECTION = 48;
    private static final int TAG_ROWS = 4;
    private static final int MAX_EXAMPLES = 12;

    private final FaceScreen parent;
    private final Face face;
    private final boolean send;
    private final int index;
    private final Entry initial;
    private Matcher matcher;
    private final ItemStack baseItem;
    private final Fluid baseFluid;
    /** Items (as stacks) and fluids whose shared tags are listed. */
    private final List<Object> examples = new ArrayList<>();
    private List<ResourceLocation> tags = new ArrayList<>();
    @Nullable
    private ResourceLocation selectedTag;
    private int tagScroll;
    private String amountText;
    private String slotsText;
    private EditBox amountBox;
    private EditBox slotsBox;
    private Ui.Flat conditionsButton;
    private Ui.Flat handButton;
    private boolean deleted;
    private int left;
    private int top;

    public EntryScreen(FaceScreen parent, Face face, boolean send, int index, Entry entry) {
        super(Component.translatable("screen.dimensional_logistics.entry"));
        this.parent = parent;
        this.face = face;
        this.send = send;
        this.index = index;
        this.initial = entry;
        this.matcher = entry.matcher();
        Matcher.Type type = matcher.type();
        this.baseItem = matcher.resource() == Resource.ITEM && type != Matcher.Type.ANY_ITEM
                ? (matcher.sample().isEmpty() ? new ItemStack(matcher.item()) : matcher.sample().copyWithCount(1)) : ItemStack.EMPTY;
        this.baseFluid = type == Matcher.Type.FLUID ? matcher.fluid() : Fluids.EMPTY;
        if (!baseItem.isEmpty()) {
            examples.add(baseItem);
        } else if (baseFluid != Fluids.EMPTY) {
            examples.add(baseFluid);
        }
        if (isTag()) {
            selectedTag = matcher.location();
        }
        computeTags();
        amountText = send ? String.valueOf(entry.amount()) : entry.unlimited() ? "∞" : String.valueOf(entry.amount());
        slotsText = Entry.formatSlots(entry.slots());
    }

    private boolean isTag() {
        return matcher.type() == Matcher.Type.ITEM_TAG || matcher.type() == Matcher.Type.FLUID_TAG;
    }

    private int left() {
        return left;
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        List<Matcher.Type> modes = modes();
        if (modes.size() > 1) {
            int buttonWidth = (WIDTH - 16 - (modes.size() - 1) * 2) / modes.size();
            for (int i = 0; i < modes.size(); i++) {
                Matcher.Type mode = modes.get(i);
                Ui.Flat button = new Ui.Flat(left + 8 + i * (buttonWidth + 2), top + 28, buttonWidth, 16,
                        Component.translatable("screen.dimensional_logistics.mode." + mode.getSerializedName()), () -> setMode(mode)) {
                    @Override
                    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                        selected = matcher.type() == mode || mode == Matcher.Type.ITEM_TAG && matcher.type() == Matcher.Type.FLUID_TAG;
                        super.renderWidget(graphics, mouseX, mouseY, partialTick);
                    }
                };
                addRenderableWidget(button);
            }
        }
        conditionsButton = addRenderableWidget(new Ui.Flat(left + WIDTH - 98, top + SECTION + 48, 90, 14,
                Component.translatable("screen.dimensional_logistics.conditions.edit"), () -> minecraft.setScreen(
                new ConditionScreen(this, baseItem, matcher.conditions(), list -> matcher = matcher.withConditions(list)))));
        handButton = addRenderableWidget(new Ui.Flat(left + WIDTH - 48, top + SECTION, 40, 16,
                Component.translatable("screen.dimensional_logistics.hand"), this::addHeld));
        handButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.dimensional_logistics.hand_hint")));

        amountBox = new EditBox(font, left + 8, top + 126, WIDTH - 60, 14, Component.translatable("screen.dimensional_logistics.amount"));
        amountBox.setMaxLength(19);
        amountBox.setFilter(text -> text.isEmpty() || text.equals("∞") || text.chars().allMatch(Character::isDigit));
        amountBox.setValue(amountText);
        amountBox.setResponder(text -> amountText = text);
        addRenderableWidget(amountBox);
        addRenderableWidget(new Ui.Flat(left + WIDTH - 48, top + 126, 40, 14, Component.literal(send ? "0" : "∞"),
                () -> amountBox.setValue(send ? "0" : "∞")));
        slotsBox = new EditBox(font, left + 8, top + 154, WIDTH - 16, 14, Component.translatable("screen.dimensional_logistics.slots_label"));
        slotsBox.setMaxLength(64);
        slotsBox.setValue(slotsText);
        slotsBox.setResponder(text -> slotsText = text);
        slotsBox.setHint(Component.translatable("screen.dimensional_logistics.slots_all").withStyle(ChatFormatting.DARK_GRAY));
        slotsBox.visible = matcher.resource() == Resource.ITEM;
        addRenderableWidget(slotsBox);

        Ui.Flat delete = new Ui.Flat(left + 8, top + HEIGHT - 20, 70, 16, Component.translatable("screen.dimensional_logistics.delete"), () -> {
            deleted = true;
            onClose();
        });
        delete.color = Ui.DANGER;
        addRenderableWidget(delete);
        addRenderableWidget(new Ui.Flat(left + WIDTH - 78, top + HEIGHT - 20, 70, 16, Component.translatable("gui.done"), this::onClose));
        updateWidgets();
    }

    private void updateWidgets() {
        if (conditionsButton != null) {
            conditionsButton.visible = matcher.type() == Matcher.Type.ITEM_NBT;
            handButton.visible = isTag();
        }
    }

    /** For the tome: what has been typed into the amount. */
    public EntryScreen previewAmount(String amount) {
        amountBox.setValue(amount);
        return this;
    }

    public EntryScreen previewMode(Matcher.Type mode) {
        setMode(mode);
        return this;
    }

    private List<Matcher.Type> modes() {
        if (!baseItem.isEmpty()) {
            return List.of(Matcher.Type.ITEM, Matcher.Type.ITEM_NBT, Matcher.Type.ITEM_TAG);
        }
        if (baseFluid != Fluids.EMPTY) {
            return List.of(Matcher.Type.FLUID, Matcher.Type.FLUID_TAG);
        }
        return List.of(matcher.type());
    }

    private void setMode(Matcher.Type mode) {
        matcher = switch (mode) {
            case ITEM -> Matcher.item(baseItem);
            case ITEM_NBT -> matcher.type() == Matcher.Type.ITEM_NBT ? matcher : Matcher.nbt(baseItem);
            case ITEM_TAG, FLUID_TAG -> {
                if (selectedTag == null && !tags.isEmpty()) {
                    selectedTag = tags.getFirst();
                }
                yield tagMatcher(matcher);
            }
            case FLUID -> Matcher.fluid(baseFluid);
            default -> matcher;
        };
        updateWidgets();
    }

    private Matcher tagMatcher(Matcher otherwise) {
        if (selectedTag == null) {
            return otherwise;
        }
        ItemStack firstItem = firstItem();
        return firstItem.isEmpty() ? Matcher.fluidTag(selectedTag) : Matcher.itemTag(selectedTag, firstItem);
    }

    private ItemStack firstItem() {
        for (Object example : examples) {
            if (example instanceof ItemStack stack) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private boolean hasFluids() {
        return examples.stream().anyMatch(example -> example instanceof Fluid);
    }

    /** The tags every example is in; items and fluids are compared by the tags' names. */
    private void computeTags() {
        Set<ResourceLocation> common = null;
        for (Object example : examples) {
            Set<ResourceLocation> its = new HashSet<>();
            if (example instanceof ItemStack stack) {
                stack.getTags().map(TagKey::location).forEach(its::add);
            } else if (example instanceof Fluid fluid) {
                fluid.builtInRegistryHolder().tags().map(TagKey::location).forEach(its::add);
            }
            if (common == null) {
                common = its;
            } else {
                common.retainAll(its);
            }
        }
        tags = new ArrayList<>(common == null ? Set.of() : common);
        tags.sort((a, b) -> a.toString().compareTo(b.toString()));
        if (selectedTag != null && !tags.contains(selectedTag) && examples.size() <= 1) {
            // Kept, so that a tag chosen before still shows even when the example is not in it here.
            tags.add(0, selectedTag);
        } else if (selectedTag != null && !tags.contains(selectedTag)) {
            selectedTag = tags.isEmpty() ? null : tags.getFirst();
        }
        tagScroll = Math.clamp(tagScroll, 0, Math.max(0, tags.size() - TAG_ROWS));
    }

    /** Dropped in from JEI or taken from the hand: one more thing the tag must hold. */
    public void addExample(Object thing) {
        Object example = switch (thing) {
            case ItemStack stack when !stack.isEmpty() -> stack.copyWithCount(1);
            case FluidStack stack when !stack.isEmpty() -> stack.getFluid();
            case Fluid fluid when fluid != Fluids.EMPTY -> fluid;
            default -> null;
        };
        if (example == null || examples.size() >= MAX_EXAMPLES || examples.stream().anyMatch(e -> same(e, example))) {
            return;
        }
        examples.add(example);
        computeTags();
        if (isTag()) {
            matcher = tagMatcher(matcher);
        }
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof ItemStack x && b instanceof ItemStack y) {
            return x.is(y.getItem());
        }
        return a.equals(b);
    }

    private void addHeld() {
        if (minecraft.player == null) {
            return;
        }
        ItemStack stack = minecraft.player.getMainHandItem();
        if (stack.isEmpty() || stack.is(DimensionalLogistics.ICOSAHEDRON_ITEM.get())) {
            stack = minecraft.player.getOffhandItem();
        }
        addExample(stack);
    }

    /** Where things can be dropped from JEI, or null while not in tag mode. */
    @Nullable
    public Rect2i examplesArea() {
        return isTag() ? new Rect2i(left + 8, top + SECTION, MAX_EXAMPLES * 17, 16) : null;
    }

    private Rect2i tagArea() {
        return new Rect2i(left + 8, top + SECTION + 20, WIDTH - 16, TAG_ROWS * 11);
    }

    /** Drawn by render itself, before everything else; Screen.render would otherwise draw it over the page. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xB0050508);
        Ui.panel(graphics, left, top, WIDTH, HEIGHT);
        Labels.drawIcon(graphics, matcher, left + 8, top + 7);
        graphics.drawString(font, Ui.trim(font, matcher.describe().getString(), WIDTH - 40), left + 30, top + 8, Ui.TEXT, false);
        graphics.drawString(font, Component.translatable(send ? "screen.dimensional_logistics.send" : "screen.dimensional_logistics.receive"),
                left + 30, top + 18, send ? Ui.SEND : Ui.RECEIVE, false);
        int y = top + SECTION;
        Object tooltip = null;
        switch (matcher.type()) {
            case ITEM_NBT -> drawConditions(graphics, y);
            case ITEM_TAG, FLUID_TAG -> tooltip = drawTags(graphics, y, mouseX, mouseY);
            case ITEM -> graphics.drawWordWrap(font, Component.translatable("screen.dimensional_logistics.item_explain"), left + 8, y, WIDTH - 16, Ui.MUTED);
            case FLUID -> graphics.drawWordWrap(font, Component.translatable("screen.dimensional_logistics.fluid_explain"), left + 8, y, WIDTH - 16, Ui.MUTED);
            default -> {
            }
        }
        Resource resource = matcher.resource();
        graphics.drawString(font, Component.translatable(send ? "screen.dimensional_logistics.keep_label" : "screen.dimensional_logistics.fill_label",
                Component.translatable(resource.unitKey(), "")), left + 8, top + 116, Ui.MUTED, false);
        if (slotsBox.visible) {
            graphics.drawString(font, Component.translatable("screen.dimensional_logistics.slots_label"), left + 8, top + 144, Ui.MUTED, false);
        }
        Component explain = Component.translatable(send ? "screen.dimensional_logistics.keep_explain" : "screen.dimensional_logistics.fill_explain");
        graphics.drawWordWrap(font, explain, left + 8, top + (slotsBox.visible ? 172 : 146), WIDTH - 16, Ui.MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (tooltip instanceof ItemStack stack) {
            graphics.renderTooltip(font, stack, mouseX, mouseY);
        } else if (tooltip instanceof Fluid fluid) {
            graphics.renderTooltip(font, fluid.getFluidType().getDescription(), mouseX, mouseY);
        }
    }

    private void drawConditions(GuiGraphics graphics, int y) {
        List<Condition> conditions = matcher.conditions();
        if (conditions.isEmpty()) {
            graphics.drawWordWrap(font, Component.translatable("screen.dimensional_logistics.conditions.none"), left + 8, y, WIDTH - 16, Ui.MUTED);
            return;
        }
        for (int i = 0; i < Math.min(conditions.size(), 4); i++) {
            String line = (i == 0 ? "" : Component.translatable(conditions.get(i).or() ? "screen.dimensional_logistics.or"
                    : "screen.dimensional_logistics.and").getString() + " ") + ConditionScreen.describe(conditions.get(i), baseItem).getString();
            graphics.drawString(font, Ui.trim(font, line, WIDTH - 16), left + 8 + (i == 0 ? 0 : 0), y + i * 11, 0xFF7DFFB0, false);
        }
        if (conditions.size() > 4) {
            graphics.drawString(font, "…", left + 8, y + 44, Ui.MUTED, false);
        }
    }

    @Nullable
    private Object drawTags(GuiGraphics graphics, int y, int mouseX, int mouseY) {
        Object hovered = null;
        Rect2i area = examplesArea();
        graphics.fill(area.getX() - 1, area.getY() - 1, area.getX() + area.getWidth() + 1, area.getY() + area.getHeight() + 1, 0xFF15151D);
        for (int i = 0; i < examples.size(); i++) {
            int x = area.getX() + i * 17;
            Object example = examples.get(i);
            if (example instanceof ItemStack stack) {
                graphics.renderItem(stack, x, area.getY());
            } else {
                Labels.drawFluid(graphics, (Fluid) example, x, area.getY());
            }
            if (mouseX >= x && mouseX < x + 16 && mouseY >= area.getY() && mouseY < area.getY() + 16) {
                hovered = example;
            }
        }
        if (examples.size() < 2) {
            Ui.small(graphics, Component.translatable("screen.dimensional_logistics.tag_drop").getString(),
                    area.getX() + examples.size() * 17 + 3, area.getY() + 5, Ui.MUTED, false);
        }
        Rect2i list = tagArea();
        if (tags.isEmpty()) {
            graphics.drawString(font, Component.translatable("screen.dimensional_logistics.no_tags"), list.getX(), list.getY() + 2, Ui.MUTED, false);
        }
        for (int row = 0; row < TAG_ROWS && tagScroll + row < tags.size(); row++) {
            ResourceLocation tag = tags.get(tagScroll + row);
            int ry = list.getY() + row * 11;
            boolean chosen = tag.equals(selectedTag);
            boolean over = mouseX >= list.getX() && mouseX < list.getX() + list.getWidth() && mouseY >= ry && mouseY < ry + 11;
            if (chosen || over) {
                graphics.fill(list.getX(), ry, list.getX() + list.getWidth(), ry + 11, chosen ? 0x50FFE27A : 0x20FFFFFF);
            }
            graphics.drawString(font, Ui.trim(font, "#" + tag, list.getWidth() - 4), list.getX() + 2, ry + 2, chosen ? 0xFFFFE27A : Ui.TEXT, false);
        }
        if (tags.size() > TAG_ROWS) {
            String more = (tagScroll + 1) + "-" + Math.min(tags.size(), tagScroll + TAG_ROWS) + "/" + tags.size();
            Ui.small(graphics, more, list.getX() + list.getWidth() - font.width(more) * 0.6F, list.getY() - 7, Ui.MUTED, false);
        }
        return hovered;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!isTag()) {
            return false;
        }
        Rect2i area = examplesArea();
        if (area.contains((int) mouseX, (int) mouseY)) {
            int i = ((int) mouseX - area.getX()) / 17;
            if (i < examples.size() && examples.size() > 1 && (button == 1 || hasShiftDown())) {
                examples.remove(i);
                computeTags();
                matcher = tagMatcher(matcher);
            }
            return true;
        }
        Rect2i list = tagArea();
        if (list.contains((int) mouseX, (int) mouseY)) {
            int row = tagScroll + ((int) mouseY - list.getY()) / 11;
            if (row < tags.size()) {
                selectedTag = tags.get(row);
                matcher = tagMatcher(matcher);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isTag() && tagArea().contains((int) mouseX, (int) mouseY)) {
            tagScroll = Math.clamp(tagScroll - (int) Math.signum(scrollY), 0, Math.max(0, tags.size() - TAG_ROWS));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private Entry result() {
        String text = amountText.trim();
        long amount;
        if (text.isEmpty() || text.equals("∞")) {
            amount = send ? 0 : Entry.UNLIMITED;
        } else {
            try {
                amount = Long.parseLong(text);
            } catch (NumberFormatException tooLarge) {
                amount = Entry.UNLIMITED;
            }
        }
        List<Integer> slots = matcher.resource() == Resource.ITEM ? Entry.parseSlots(slotsText) : List.of();
        return new Entry(matcher, amount, slots);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        Entry result = deleted ? null : result();
        parent.replace(face, send, index, result);
        // Items and fluids dropped together: the fluids get the same tag as an entry of their own.
        if (result != null && matcher.type() == Matcher.Type.ITEM_TAG && hasFluids() && selectedTag != null) {
            parent.add(send, Matcher.fluidTag(selectedTag));
        }
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
