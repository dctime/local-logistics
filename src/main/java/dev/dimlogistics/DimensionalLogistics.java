package dev.dimlogistics;

import dev.dimlogistics.core.IcosahedronBlock;
import dev.dimlogistics.core.IcosahedronBlockEntity;
import dev.dimlogistics.core.IcosahedronItem;
import dev.dimlogistics.core.TomeItem;
import dev.dimlogistics.logic.NetworkConfig;
import dev.dimlogistics.logic.SelectMode;
import dev.dimlogistics.network.ModNetwork;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(DimensionalLogistics.MOD_ID)
public class DimensionalLogistics {
    public static final String MOD_ID = "dimensional_logistics";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);

    public static final DeferredBlock<IcosahedronBlock> ICOSAHEDRON = BLOCKS.registerBlock("icosahedron", IcosahedronBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(0.3F)
                    .sound(SoundType.AMETHYST)
                    .lightLevel(state -> 7)
                    .noCollission()
                    .noOcclusion());

    public static final DeferredItem<IcosahedronItem> ICOSAHEDRON_ITEM = ITEMS.registerItem("icosahedron",
            props -> new IcosahedronItem(ICOSAHEDRON.get(), props), new Item.Properties().stacksTo(1).rarity(Rarity.RARE));

    public static final DeferredItem<TomeItem> TOME = ITEMS.registerItem("dimensional_tome", TomeItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<IcosahedronBlockEntity>> ICOSAHEDRON_ENTITY =
            BLOCK_ENTITIES.register("icosahedron", () -> BlockEntityType.Builder.of(IcosahedronBlockEntity::new, ICOSAHEDRON.get()).build(null));

    /** What an icosahedron is bound to and how it shares, on the item and when it is picked up again. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<NetworkConfig>> NETWORK =
            COMPONENTS.registerComponentType("network", builder -> builder
                    .persistent(NetworkConfig.CODEC)
                    .networkSynchronized(NetworkConfig.STREAM_CODEC)
                    .cacheEncoding());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SelectMode>> SELECT_MODE =
            COMPONENTS.registerComponentType("select_mode", builder -> builder
                    .persistent(SelectMode.CODEC)
                    .networkSynchronized(SelectMode.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> SELECT_DISTANCE =
            COMPONENTS.registerComponentType("select_distance", builder -> builder
                    .persistent(Codec.intRange(1, 64))
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /** The first corner of an area that is being picked. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> CORNER =
            COMPONENTS.registerComponentType("corner", builder -> builder
                    .persistent(BlockPos.CODEC)
                    .networkSynchronized(BlockPos.STREAM_CODEC));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.dimensional_logistics"))
            .icon(() -> ICOSAHEDRON_ITEM.get().getDefaultInstance())
            .displayItems((params, output) -> {
                output.accept(TOME.get());
                output.accept(ICOSAHEDRON_ITEM.get());
            })
            .build());

    /** Set by the client, where screens can be shown. */
    public static Runnable openTome = () -> {};
    /** Development checks write here. */
    public static java.util.function.Consumer<String> LOGGER_SMOKE = message -> com.mojang.logging.LogUtils.getLogger().info("[dimensional_logistics] {}", message);
    public static Consumer<BlockPos> openNetwork = pos -> {};

    public DimensionalLogistics(IEventBus modBus, ModContainer container) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        TABS.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener(ModNetwork::register);
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
