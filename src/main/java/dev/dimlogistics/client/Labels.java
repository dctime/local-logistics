package dev.dimlogistics.client;

import dev.dimlogistics.compat.ChemicalCompat;
import dev.dimlogistics.compat.Mods;
import dev.dimlogistics.logic.Entry;
import dev.dimlogistics.logic.Node;
import dev.dimlogistics.logic.Resource;
import dev.dimlogistics.logic.Selection;
import dev.dimlogistics.transfer.Flow;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** Names and numbers as players read them. */
public final class Labels {
    private Labels() {}

    /** A bound place by its given name, or else by what it is. */
    public static Component name(Node node, java.util.function.Function<net.minecraft.core.BlockPos, BlockState> level) {
        if (!node.name().isEmpty()) {
            return Component.literal(node.name());
        }
        Selection selection = node.selection();
        BlockState state = level.apply(selection.a());
        return switch (selection.kind()) {
            case SINGLE -> state.getBlock().getName();
            case CONNECTED -> Component.translatable("label.dimensional_logistics.connected", state.getBlock().getName(), selection.size());
            case REMOTE -> state.isAir() ? Component.translatable("label.dimensional_logistics.remote") : state.getBlock().getName();
            case AREA -> Component.translatable("label.dimensional_logistics.area", (int) selection.box().getXsize(),
                    (int) selection.box().getYsize(), (int) selection.box().getZsize());
            case LINK -> Component.translatable("label.dimensional_logistics.link");
        };
    }

    public static String number(double value) {
        if (value >= 1.0E9) {
            return String.format(Locale.ROOT, "%.1fG", value / 1.0E9);
        } else if (value >= 1.0E6) {
            return String.format(Locale.ROOT, "%.1fM", value / 1.0E6);
        } else if (value >= 1.0E4) {
            return String.format(Locale.ROOT, "%.1fk", value / 1.0E3);
        } else if (value >= 100 || value == Math.rint(value)) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    public static Component amount(Resource resource, double value) {
        return Component.translatable(resource.unitKey(), number(value));
    }

    /** The number on an entry: what is kept back on a send list, what is filled up to on a receive list. */
    public static String entryAmount(Entry entry, boolean send) {
        if (entry.unlimited()) {
            return send ? "0" : "∞";
        }
        return number(entry.amount());
    }

    public static Component flowName(Flow flow) {
        return switch (flow.resource()) {
            case ITEM -> flow.icon().isEmpty() ? Component.literal(flow.id()) : flow.icon().getHoverName();
            case FLUID -> BuiltInRegistries.FLUID.getOptional(ResourceLocation.tryParse(flow.id()))
                    .map(fluid -> fluid.getFluidType().getDescription()).orElse(Component.literal(flow.id()));
            case ENERGY -> Component.translatable("matcher.dimensional_logistics.energy");
            case CHEMICAL -> Mods.MEKANISM && ResourceLocation.tryParse(flow.id()) != null
                    ? ChemicalCompat.name(ResourceLocation.parse(flow.id())) : Component.literal(flow.id());
            case SOURCE -> Component.translatable("matcher.dimensional_logistics.source");
        };
    }

    public static Component name(Node node) {
        return name(node, pos -> Minecraft.getInstance().level.getBlockState(pos));
    }

    /** What to draw for an entry; a tag shows each thing in it in turn, one a second. */
    public static net.minecraft.world.item.ItemStack icon(dev.dimlogistics.logic.Matcher matcher) {
        java.util.List<net.minecraft.world.item.ItemStack> all = switch (matcher.type()) {
            case ITEM_TAG -> tagItems(matcher.id());
            default -> java.util.List.of();
        };
        if (all.isEmpty()) {
            return matcher.icon();
        }
        return all.get((int) (System.currentTimeMillis() / 1000 % all.size()));
    }

    private static final java.util.Map<String, java.util.List<net.minecraft.world.item.ItemStack>> TAG_ICONS = new java.util.HashMap<>();

    private static java.util.List<net.minecraft.world.item.ItemStack> tagItems(String id) {
        return TAG_ICONS.computeIfAbsent("i" + id, k -> {
            net.minecraft.resources.ResourceLocation location = net.minecraft.resources.ResourceLocation.tryParse(id);
            if (location == null) {
                return java.util.List.of();
            }
            java.util.List<net.minecraft.world.item.ItemStack> list = new java.util.ArrayList<>();
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, location))
                    .forEach(holder -> list.add(new net.minecraft.world.item.ItemStack(holder)));
            return list;
        });
    }

    private static final java.util.Map<String, java.util.List<net.minecraft.world.level.material.Fluid>> TAG_FLUIDS = new java.util.HashMap<>();

    private static java.util.List<net.minecraft.world.level.material.Fluid> tagFluids(String id) {
        return TAG_FLUIDS.computeIfAbsent(id, k -> {
            net.minecraft.resources.ResourceLocation location = net.minecraft.resources.ResourceLocation.tryParse(id);
            if (location == null) {
                return java.util.List.of();
            }
            java.util.List<net.minecraft.world.level.material.Fluid> list = new java.util.ArrayList<>();
            net.minecraft.core.registries.BuiltInRegistries.FLUID.getTagOrEmpty(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, location))
                    .forEach(holder -> {
                        // Flowing lava looks like still lava; one of each is enough.
                        if (holder.value().isSource(holder.value().defaultFluidState())) {
                            list.add(holder.value());
                        }
                    });
            return list;
        });
    }

    /** An entry's picture: a fluid as itself, as JEI shows it, a chemical as its colour, anything else as an item. */
    public static void drawIcon(net.minecraft.client.gui.GuiGraphics graphics, dev.dimlogistics.logic.Matcher matcher, int x, int y) {
        switch (matcher.type()) {
            case FLUID -> drawFluid(graphics, matcher.fluid(), x, y);
            case FLUID_TAG -> {
                java.util.List<net.minecraft.world.level.material.Fluid> fluids = tagFluids(matcher.id());
                if (fluids.isEmpty()) {
                    graphics.renderItem(matcher.icon(), x, y);
                } else {
                    drawFluid(graphics, fluids.get((int) (System.currentTimeMillis() / 1000 % fluids.size())), x, y);
                }
            }
            case CHEMICAL -> {
                if (dev.dimlogistics.compat.Mods.MEKANISM) {
                    graphics.fill(x + 2, y + 2, x + 14, y + 14, dev.dimlogistics.compat.ChemicalCompat.color(matcher.location()));
                } else {
                    graphics.renderItem(matcher.icon(), x, y);
                }
            }
            default -> graphics.renderItem(icon(matcher), x, y);
        }
    }

    /** The still texture of a fluid in its colour, 16 by 16. */
    public static void drawFluid(net.minecraft.client.gui.GuiGraphics graphics, net.minecraft.world.level.material.Fluid fluid, int x, int y) {
        if (fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY) {
            graphics.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET), x, y);
            return;
        }
        net.neoforged.neoforge.fluids.FluidStack stack = new net.neoforged.neoforge.fluids.FluidStack(fluid, 1000);
        net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions type =
                net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid);
        net.minecraft.resources.ResourceLocation still = type.getStillTexture(stack);
        if (still == null) {
            graphics.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET), x, y);
            return;
        }
        net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = net.minecraft.client.Minecraft.getInstance()
                .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(still);
        int tint = type.getTintColor(stack);
        float alpha = (tint >>> 24) == 0 ? 1 : (tint >>> 24) / 255F;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.blit(x, y, 0, 16, 16, sprite, (tint >> 16 & 255) / 255F, (tint >> 8 & 255) / 255F, (tint & 255) / 255F, alpha);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** Tags can change when data packs reload. */
    public static void clearTagIcons() {
        TAG_ICONS.clear();
        TAG_FLUIDS.clear();
    }
}
