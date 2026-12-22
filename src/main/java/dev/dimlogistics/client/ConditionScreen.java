package dev.dimlogistics.client;

import dev.dimlogistics.logic.Condition;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * The data an item can have, as rows of conditions: durability, each enchantment and its level, any enchantment,
 * the name, the potion, any other piece of data. Rows are joined by and or by or; and binds first.
 */
public class ConditionScreen extends Screen {
    private static final int WIDTH = 316;
    private static final int ROW = 20;
    private static final int HEIGHT = 34 + Condition.MAX * ROW + 28;
    private static final List<String> COMMON_DATA = List.of("minecraft:custom_name", "minecraft:lore", "minecraft:damage",
            "minecraft:enchantments", "minecraft:stored_enchantments", "minecraft:potion_contents", "minecraft:dyed_color", "minecraft:trim",
            "minecraft:custom_model_data", "minecraft:unbreakable", "minecraft:repair_cost", "minecraft:custom_data");

    private final Screen parent;
    private final ItemStack example;
    private final Consumer<List<Condition>> done;
    private final List<Condition> rows;
    private final List<Condition.Kind> kinds = new ArrayList<>();
    private final List<String> enchantments = new ArrayList<>();
    private final List<String> potions = new ArrayList<>();
    private final List<String> data = new ArrayList<>();
    private int left;
    private int top;

    public ConditionScreen(Screen parent, ItemStack example, List<Condition> conditions, Consumer<List<Condition>> done) {
        super(Component.translatable("screen.dimensional_logistics.conditions"));
        this.parent = parent;
        this.example = example;
        this.done = done;
        this.rows = new ArrayList<>(conditions);
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        if (kinds.isEmpty()) {
            options();
        }
        for (int i = 0; i < rows.size(); i++) {
            row(i, top + 34 + i * ROW);
        }
        Ui.Flat add = new Ui.Flat(left + 8, top + HEIGHT - 22, 90, 16, Component.translatable("screen.dimensional_logistics.conditions.add"), () -> {
            rows.add(fresh());
            rebuildWidgets();
        });
        add.active = rows.size() < Condition.MAX;
        addRenderableWidget(add);
        addRenderableWidget(new Ui.Flat(left + WIDTH - 78, top + HEIGHT - 22, 70, 16, Component.translatable("gui.done"), this::onClose));
    }

    /** What this item can have, to choose from. */
    private void options() {
        boolean book = example.is(Items.BOOK) || example.is(Items.ENCHANTED_BOOK);
        if (minecraft.level != null) {
            for (Holder.Reference<Enchantment> holder : minecraft.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).holders().toList()) {
                String id = holder.key().location().toString();
                if (book || holder.value().isSupportedItem(example) || Condition.level(example, id) > 0) {
                    enchantments.add(id);
                }
            }
        }
        if (example.has(DataComponents.POTION_CONTENTS)) {
            BuiltInRegistries.POTION.keySet().stream().map(ResourceLocation::toString).sorted().forEach(potions::add);
        }
        Set<String> found = new LinkedHashSet<>();
        example.getComponentsPatch().entrySet().forEach(e -> found.add(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey()).toString()));
        found.addAll(COMMON_DATA);
        data.addAll(found);
        if (example.isDamageableItem()) {
            kinds.add(Condition.Kind.DURABILITY);
        }
        if (!enchantments.isEmpty()) {
            kinds.add(Condition.Kind.ENCHANTMENT);
            kinds.add(Condition.Kind.ENCHANTED);
        }
        kinds.add(Condition.Kind.NAME);
        if (!potions.isEmpty()) {
            kinds.add(Condition.Kind.POTION);
        }
        kinds.add(Condition.Kind.DATA);
    }

    private List<String> keys(Condition.Kind kind) {
        return switch (kind) {
            case ENCHANTMENT -> enchantments;
            case POTION -> potions;
            case DATA -> data;
            default -> List.of();
        };
    }

    /** A new row, filled in from the example, so that it holds for the example to begin with. */
    private Condition fresh() {
        return start(kinds.getFirst(), !rows.isEmpty() && rows.getLast().or());
    }

    private Condition start(Condition.Kind kind, boolean or) {
        Condition condition = new Condition(kind, "", kind.ops.getFirst(), "", or);
        return switch (kind) {
            case DURABILITY -> condition.withValue(String.valueOf(example.getMaxDamage() - example.getDamageValue()));
            case ENCHANTMENT -> {
                String id = enchantments.stream().filter(e -> Condition.level(example, e) > 0).findFirst().orElse(enchantments.getFirst());
                yield condition.withKey(id).withValue(String.valueOf(Math.max(1, Condition.level(example, id))));
            }
            case NAME -> condition.withValue(example.getHoverName().getString());
            case POTION -> condition.withKey(example.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                    .flatMap(Holder::unwrapKey).map(k -> k.location().toString()).orElse(potions.getFirst()));
            case DATA -> condition.withKey(data.getFirst());
            default -> condition;
        };
    }

    private void row(int i, int y) {
        Condition condition = rows.get(i);
        int x = left + 8;
        if (i > 0) {
            addRenderableWidget(new Ui.Flat(x, y, 24, 16, Component.translatable(condition.or() ? "screen.dimensional_logistics.or"
                    : "screen.dimensional_logistics.and"), () -> set(i, condition.withOr(!condition.or()))));
        }
        x += 26;
        addRenderableWidget(new Ui.Flat(x, y, 68, 16, Component.translatable("condition.dimensional_logistics." + condition.kind().getSerializedName()),
                () -> {
                    int at = kinds.indexOf(condition.kind());
                    set(i, start(kinds.get((at + 1) % kinds.size()), condition.or()));
                }));
        x += 70;
        List<String> keys = keys(condition.kind());
        if (!keys.isEmpty()) {
            addRenderableWidget(new Ui.Flat(x, y, 88, 16, Component.literal(Ui.trim(font, keyName(condition.kind(), condition.key()).getString(), 82)),
                    () -> {
                        int at = keys.indexOf(condition.key());
                        String next = keys.get((at + (hasShiftDown() ? keys.size() - 1 : 1)) % keys.size());
                        set(i, condition.kind() == Condition.Kind.ENCHANTMENT ? condition.withKey(next) : condition.withKey(next));
                    }));
        }
        x += 90;
        addRenderableWidget(new Ui.Flat(x, y, 22, 16, Component.literal(condition.op().symbol), () -> {
            List<Condition.Op> ops = condition.kind().ops;
            set(i, condition.withOp(ops.get((ops.indexOf(condition.op()) + 1) % ops.size())));
        }));
        x += 24;
        if (condition.kind() == Condition.Kind.DURABILITY || condition.kind() == Condition.Kind.ENCHANTMENT || condition.kind() == Condition.Kind.NAME) {
            EditBox box = new EditBox(font, x, y + 1, 70, 14, Component.empty());
            boolean number = condition.kind() != Condition.Kind.NAME;
            box.setMaxLength(number ? 9 : 64);
            if (number) {
                box.setFilter(text -> text.chars().allMatch(Character::isDigit));
            }
            box.setValue(condition.value());
            box.setResponder(text -> rows.set(i, rows.get(i).withValue(text)));
            addRenderableWidget(box);
        }
        x += 72;
        Ui.Flat remove = new Ui.Flat(x, y, 14, 16, Component.literal("×"), () -> {
            rows.remove(i);
            rebuildWidgets();
        });
        remove.color = Ui.DANGER;
        addRenderableWidget(remove);
    }

    private void set(int i, Condition condition) {
        rows.set(i, condition);
        rebuildWidgets();
    }

    static Component keyName(Condition.Kind kind, String key) {
        ResourceLocation id = ResourceLocation.tryParse(key);
        if (id == null) {
            return Component.literal(key);
        }
        return switch (kind) {
            case ENCHANTMENT -> Component.translatable("enchantment." + id.getNamespace() + "." + id.getPath());
            case POTION -> Component.translatable("item.minecraft.potion.effect." + id.getPath());
            default -> Component.literal(id.getNamespace().equals("minecraft") ? id.getPath() : key);
        };
    }

    /** One line for a condition, as it reads. */
    static Component describe(Condition condition, ItemStack example) {
        Component kind = Component.translatable("condition.dimensional_logistics." + condition.kind().getSerializedName());
        String op = condition.op().symbol;
        return switch (condition.kind()) {
            case DURABILITY -> Component.empty().append(kind).append(" " + op + " " + condition.value() + " / " + example.getMaxDamage());
            case ENCHANTMENT -> Component.empty().append(keyName(condition.kind(), condition.key())).append(" " + op + " " + condition.value());
            case ENCHANTED -> Component.empty().append(kind).append(" " + op);
            case NAME -> Component.empty().append(kind).append(" " + op + " \"" + condition.value() + "\"");
            case POTION, DATA -> Component.empty().append(kind).append(" " + op + " ").append(keyName(condition.kind(), condition.key()));
        };
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xB0050508);
        Ui.panel(graphics, left, top, WIDTH, HEIGHT);
        graphics.renderItem(example, left + 8, top + 6);
        graphics.drawString(font, Component.translatable("screen.dimensional_logistics.conditions.title", example.getHoverName()), left + 28, top + 7,
                Ui.TEXT, false);
        graphics.drawString(font, Ui.trim(font, Component.translatable("screen.dimensional_logistics.conditions.rule").getString(), WIDTH - 36),
                left + 28, top + 18, Ui.MUTED, false);
        if (rows.isEmpty()) {
            graphics.drawWordWrap(font, Component.translatable("screen.dimensional_logistics.conditions.none"), left + 8, top + 40, WIDTH - 16, Ui.MUTED);
        }
        // Whether the example itself passes, so that a mistake shows at once.
        boolean passes = Condition.all(rows, example, example);
        Component check = Component.translatable(passes ? "screen.dimensional_logistics.conditions.passes" : "screen.dimensional_logistics.conditions.fails");
        graphics.drawString(font, check, left + 104, top + HEIGHT - 18, passes ? 0xFF7DFFB0 : 0xFFFF8080, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        done.accept(List.copyOf(rows));
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
