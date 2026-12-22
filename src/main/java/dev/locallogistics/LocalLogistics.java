package dev.locallogistics;

import dev.locallogistics.core.IcosahedronBlock;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.core.IcosahedronItem;
import dev.locallogistics.core.TomeItem;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.SelectMode;
import dev.locallogistics.network.ModNetwork;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import dev.locallogistics.port.ItemData;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(LocalLogistics.MOD_ID)
public class LocalLogistics {
    public static final String MOD_ID = "local_logistics";

    private static final DeferredRegister<net.minecraft.world.level.block.Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final RegistryObject<IcosahedronBlock> ICOSAHEDRON = BLOCKS.register("icosahedron", () -> new IcosahedronBlock(
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(0.3F)
                    .sound(SoundType.AMETHYST)
                    .lightLevel(state -> 7)
                    .noCollission()
                    .noOcclusion()));

    public static final RegistryObject<IcosahedronItem> ICOSAHEDRON_ITEM = ITEMS.register("icosahedron",
            () -> new IcosahedronItem(ICOSAHEDRON.get(), new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final RegistryObject<TomeItem> TOME = ITEMS.register("logistics_tome",
            () -> new TomeItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<IcosahedronBlockEntity>> ICOSAHEDRON_ENTITY =
            BLOCK_ENTITIES.register("icosahedron", () -> BlockEntityType.Builder.of(IcosahedronBlockEntity::new, ICOSAHEDRON.get()).build(null));

    /** What an icosahedron is bound to and how it shares, on the item and when it is picked up again. */
    public static final ItemData<NetworkConfig> NETWORK = new ItemData<>("network", NetworkConfig.CODEC);
    public static final ItemData<SelectMode> SELECT_MODE = new ItemData<>("select_mode", SelectMode.CODEC);
    public static final ItemData<Integer> SELECT_DISTANCE = new ItemData<>("select_distance", Codec.intRange(1, 64));
    /** The first corner of an area that is being picked. */
    public static final ItemData<BlockPos> CORNER = new ItemData<>("corner", BlockPos.CODEC);

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.local_logistics"))
            .icon(() -> ICOSAHEDRON_ITEM.get().getDefaultInstance())
            .displayItems((params, output) -> {
                output.accept(TOME.get());
                output.accept(ICOSAHEDRON_ITEM.get());
            })
            .build());

    /** Set by the client, where screens can be shown. */
    public static Runnable openTome = () -> {};
    /** Development checks write here. */
    public static java.util.function.Consumer<String> LOGGER_SMOKE = message -> com.mojang.logging.LogUtils.getLogger().info("[local_logistics] {}", message);
    public static Consumer<BlockPos> openNetwork = pos -> {};

    public LocalLogistics() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        TABS.register(modBus);
        ModNetwork.register();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, Config.SPEC);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
