package dev.locallogistics.gametest;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Face;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Matcher;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Selection;
import dev.locallogistics.logic.Sharing;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(LocalLogistics.MOD_ID)
@PrefixGameTestTemplate(false)
public class NetworkGameTests {
    private static final BlockPos HUB = new BlockPos(3, 3, 3);
    private static final BlockPos A = new BlockPos(1, 1, 1);
    private static final BlockPos B = new BlockPos(1, 1, 3);
    private static final BlockPos C = new BlockPos(5, 1, 5);

    private static IcosahedronBlockEntity hub(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, LocalLogistics.ICOSAHEDRON.get());
        return helper.getBlockEntity(at);
    }

    private static IcosahedronBlockEntity hub(GameTestHelper helper) {
        return hub(helper, HUB);
    }

    private static void bind(IcosahedronBlockEntity hub, Selection selection, Face face, List<Entry> send, List<Entry> receive) {
        NetworkConfig config = hub.config().add(selection);
        Node node = config.nodes().getLast().withRules(face, new FaceRules(send, receive));
        hub.setConfig(config.edit(node));
    }

    private static BlockPos barrel(GameTestHelper helper, BlockPos at, ItemStack... stacks) {
        helper.setBlock(at, Blocks.BARREL);
        BaseContainerBlockEntity barrel = helper.getBlockEntity(at);
        for (int i = 0; i < stacks.length; i++) {
            barrel.setItem(i, stacks[i]);
        }
        return helper.absolutePos(at);
    }

    private static void sender(GameTestHelper helper, IcosahedronBlockEntity hub, BlockPos at, Entry... entries) {
        bind(hub, Selection.single(helper.absolutePos(at)), Face.UP, List.of(entries), List.of());
    }

    private static void receiver(GameTestHelper helper, IcosahedronBlockEntity hub, BlockPos at, Entry... entries) {
        bind(hub, Selection.single(helper.absolutePos(at)), Face.UP, List.of(), List.of(entries));
    }

    private static Entry send(Matcher matcher) {
        return Entry.of(matcher, true);
    }

    private static Entry receive(Matcher matcher) {
        return Entry.of(matcher, false);
    }

    private static Entry anyItemSend() {
        return send(Matcher.of(Matcher.Type.ANY_ITEM));
    }

    private static Entry anyItemReceive() {
        return receive(Matcher.of(Matcher.Type.ANY_ITEM));
    }

    private static int count(GameTestHelper helper, BlockPos at, net.minecraft.world.item.Item item) {
        BaseContainerBlockEntity container = helper.getBlockEntity(at);
        return container.countItem(item);
    }

    private static void expect(GameTestHelper helper, Object expected, Object actual, String what) {
        helper.assertTrue(Objects.equals(expected, actual), what + ": expected " + expected + ", got " + actual);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void movesItems(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, C, anyItemReceive());
        helper.succeedWhen(() -> {
            expect(helper, 128, count(helper, C, Items.COBBLESTONE), "receiver");
            expect(helper, 0, count(helper, A, Items.COBBLESTONE), "sender");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void keepsBack(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend().withAmount(10));
        receiver(helper, hub, C, anyItemReceive());
        helper.runAfterDelay(40, () -> {
            expect(helper, 10, count(helper, A, Items.COBBLESTONE), "kept");
            expect(helper, 54, count(helper, C, Items.COBBLESTONE), "sent");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fillsUpTo(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C, new ItemStack(Items.COBBLESTONE, 5));
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, C, receive(Matcher.item(new ItemStack(Items.COBBLESTONE))).withAmount(20));
        helper.runAfterDelay(40, () -> {
            expect(helper, 20, count(helper, C, Items.COBBLESTONE), "filled");
            expect(helper, 49, count(helper, A, Items.COBBLESTONE), "left");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void stoppedMovesNothing(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C);
        sender(helper, hub, A, Entry.of(Matcher.item(new ItemStack(Items.COBBLESTONE)), true));
        receiver(helper, hub, C, anyItemReceive());
        hub.setConfig(hub.config().withEnabled(false));
        helper.runAfterDelay(30, () -> {
            expect(helper, 0, count(helper, C, Items.COBBLESTONE), "cobblestone moved while stopped");
            hub.setConfig(hub.config().withEnabled(true));
        });
        helper.runAfterDelay(60, () -> {
            expect(helper, 64, count(helper, C, Items.COBBLESTONE), "cobblestone after starting again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dataConditions(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        ItemStack fresh = new ItemStack(Items.DIAMOND_SWORD);
        ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(1200);
        ItemStack sharp = worn.copy();
        sharp.enchant(helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 3);
        ItemStack dull = worn.copy();
        dull.enchant(helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 1);
        barrel(helper, A, fresh, worn, sharp, dull);
        barrel(helper, C);
        // Durability left at least 1000, or sharpness at least 3: the fresh sword and the sharp one.
        java.util.List<dev.locallogistics.logic.Condition> conditions = java.util.List.of(
                new dev.locallogistics.logic.Condition(dev.locallogistics.logic.Condition.Kind.DURABILITY, "", dev.locallogistics.logic.Condition.Op.GE, "1000", false),
                new dev.locallogistics.logic.Condition(dev.locallogistics.logic.Condition.Kind.ENCHANTMENT, "minecraft:sharpness", dev.locallogistics.logic.Condition.Op.GE, "3", true));
        sender(helper, hub, A, Entry.of(Matcher.nbt(fresh).withConditions(conditions), true));
        receiver(helper, hub, C, anyItemReceive());
        helper.runAfterDelay(30, () -> {
            expect(helper, 2, count(helper, C, Items.DIAMOND_SWORD), "swords that pass");
            expect(helper, 2, count(helper, A, Items.DIAMOND_SWORD), "swords that stay");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fillUpToHoldsAcrossFaces(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        NetworkConfig config = hub.config().add(Selection.single(helper.absolutePos(C)));
        Node node = config.nodes().getLast();
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            node = node.withRules(Face.of(side), new FaceRules(List.of(), List.of(anyItemReceive().withAmount(20))));
        }
        hub.setConfig(config.edit(node));
        helper.runAfterDelay(40, () -> {
            expect(helper, 20, count(helper, C, Items.COBBLESTONE), "filled once, not once per face");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void keepHoldsAcrossFaces(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C);
        NetworkConfig config = hub.config().add(Selection.single(helper.absolutePos(A)));
        Node node = config.nodes().getLast();
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            node = node.withRules(Face.of(side), new FaceRules(List.of(anyItemSend().withAmount(10)), List.of()));
        }
        hub.setConfig(config.edit(node));
        receiver(helper, hub, C, anyItemReceive());
        helper.runAfterDelay(40, () -> {
            expect(helper, 10, count(helper, A, Items.COBBLESTONE), "kept once, not once per face");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyIntoSlot(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, C, anyItemReceive().withSlots(List.of(5)));
        helper.runAfterDelay(40, () -> {
            BaseContainerBlockEntity barrel = helper.getBlockEntity(C);
            expect(helper, 64, barrel.getItem(5).getCount(), "slot 5");
            expect(helper, 64, barrel.countItem(Items.COBBLESTONE), "only slot 5");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyFromSlot(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 7));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend().withSlots(List.of(1, 2)));
        receiver(helper, hub, C, anyItemReceive());
        helper.runAfterDelay(40, () -> {
            expect(helper, 64, count(helper, C, Items.DIRT), "dirt from slot 1");
            expect(helper, 7, count(helper, C, Items.COBBLESTONE), "cobblestone from slot 2 only");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void exactDataOnly(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        ItemStack named = new ItemStack(Items.COBBLESTONE, 10);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("special"));
        barrel(helper, A, named.copy(), new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, C);
        sender(helper, hub, A, send(Matcher.nbt(named)));
        receiver(helper, hub, C, anyItemReceive());
        helper.runAfterDelay(40, () -> {
            expect(helper, 10, count(helper, C, Items.COBBLESTONE), "named moved");
            BaseContainerBlockEntity barrel = helper.getBlockEntity(C);
            helper.assertTrue(barrel.getItem(0).has(DataComponents.CUSTOM_NAME), "kept its name");
            expect(helper, 10, count(helper, A, Items.COBBLESTONE), "plain stayed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void byTag(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.OAK_LOG, 12), new ItemStack(Items.COBBLESTONE, 12), new ItemStack(Items.BIRCH_LOG, 3));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, C, receive(Matcher.itemTag(ResourceLocation.withDefaultNamespace("logs"), new ItemStack(Items.OAK_LOG))));
        helper.runAfterDelay(40, () -> {
            expect(helper, 12, count(helper, C, Items.OAK_LOG), "oak");
            expect(helper, 3, count(helper, C, Items.BIRCH_LOG), "birch");
            expect(helper, 12, count(helper, A, Items.COBBLESTONE), "cobblestone stays");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void nearestFirst(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, B);
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, C, anyItemReceive());
        receiver(helper, hub, B, anyItemReceive());
        hub.setConfig(hub.config().withSharing(Sharing.NEAREST));
        helper.runAfterDelay(40, () -> {
            expect(helper, 10, count(helper, B, Items.COBBLESTONE), "near");
            expect(helper, 0, count(helper, C, Items.COBBLESTONE), "far");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void evenSharing(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, B);
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, B, anyItemReceive());
        receiver(helper, hub, C, anyItemReceive());
        hub.setConfig(hub.config().withSharing(Sharing.EVEN));
        helper.runAfterDelay(40, () -> {
            expect(helper, 5, count(helper, B, Items.COBBLESTONE), "first");
            expect(helper, 5, count(helper, C, Items.COBBLESTONE), "second");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void evenGivesMoreWhenOneIsFull(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, B);
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, B, anyItemReceive().withAmount(2));
        receiver(helper, hub, C, anyItemReceive());
        hub.setConfig(hub.config().withSharing(Sharing.EVEN));
        helper.runAfterDelay(40, () -> {
            expect(helper, 2, count(helper, B, Items.COBBLESTONE), "limited");
            expect(helper, 8, count(helper, C, Items.COBBLESTONE), "the rest");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void strictSharing(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, B);
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        receiver(helper, hub, B, anyItemReceive().withAmount(3));
        receiver(helper, hub, C, anyItemReceive());
        hub.setConfig(hub.config().withSharing(Sharing.STRICT));
        helper.runAfterDelay(60, () -> {
            int b = count(helper, B, Items.COBBLESTONE);
            int c = count(helper, C, Items.COBBLESTONE);
            expect(helper, 3, b, "limited");
            helper.assertTrue(c == 3 || c == 4, "strict share, got " + c);
            expect(helper, 10 - b - c, count(helper, A, Items.COBBLESTONE), "rest stays");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void breaksBlocks(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        helper.setBlock(new BlockPos(4, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(5, 1, 1), Blocks.STONE);
        barrel(helper, C);
        bind(hub, Selection.area(helper.absolutePos(new BlockPos(4, 1, 1)), helper.absolutePos(new BlockPos(5, 1, 1))), Face.WORLD,
                List.of(anyItemSend()), List.of());
        receiver(helper, hub, C, anyItemReceive());
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 1, 1));
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 1, 1));
            expect(helper, 2, count(helper, C, Items.COBBLESTONE), "drops");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void placesBlocks(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.DIRT, 5));
        sender(helper, hub, A, anyItemSend());
        bind(hub, Selection.area(helper.absolutePos(new BlockPos(4, 1, 1)), helper.absolutePos(new BlockPos(5, 1, 2))), Face.WORLD,
                List.of(), List.of(anyItemReceive()));
        helper.succeedWhen(() -> {
            for (BlockPos pos : List.of(new BlockPos(4, 1, 1), new BlockPos(5, 1, 1), new BlockPos(4, 1, 2), new BlockPos(5, 1, 2))) {
                helper.assertBlockPresent(Blocks.DIRT, pos);
            }
            expect(helper, 1, count(helper, A, Items.DIRT), "one left");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void picksUpDrops(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, C);
        helper.spawnItem(Items.DIAMOND, 4.5F, 2, 1.5F);
        bind(hub, Selection.area(helper.absolutePos(new BlockPos(3, 1, 0)), helper.absolutePos(new BlockPos(5, 3, 2))), Face.DROPS,
                List.of(anyItemSend()), List.of());
        receiver(helper, hub, C, anyItemReceive());
        helper.succeedWhen(() -> {
            expect(helper, 1, count(helper, C, Items.DIAMOND), "picked up");
            helper.assertEntityNotPresent(EntityType.ITEM);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dropsItems(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.EMERALD, 6));
        sender(helper, hub, A, anyItemSend());
        bind(hub, Selection.area(helper.absolutePos(new BlockPos(4, 1, 4)), helper.absolutePos(new BlockPos(5, 2, 5))), Face.DROPS,
                List.of(), List.of(anyItemReceive()));
        helper.succeedWhen(() -> {
            expect(helper, 0, count(helper, A, Items.EMERALD), "sent");
            AABB box = new AABB(helper.absolutePos(new BlockPos(3, 0, 3))).inflate(4);
            int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box).stream().mapToInt(item -> item.getItem().getCount()).sum();
            expect(helper, 6, dropped, "on the ground");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dropsSpreadEvenly(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.EMERALD, 8));
        sender(helper, hub, A, anyItemSend());
        // Two by two columns, two high: every column gets two on its ground.
        bind(hub, Selection.area(helper.absolutePos(new BlockPos(4, 1, 4)), helper.absolutePos(new BlockPos(5, 2, 5))), Face.DROPS,
                List.of(), List.of(anyItemReceive()));
        helper.succeedWhen(() -> {
            expect(helper, 0, count(helper, A, Items.EMERALD), "sent");
            for (int x = 4; x <= 5; x++) {
                for (int z = 4; z <= 5; z++) {
                    AABB column = new AABB(helper.absolutePos(new BlockPos(x, 1, z))).expandTowards(0, 1, 0);
                    int here = helper.getLevel().getEntitiesOfClass(ItemEntity.class, column).stream().mapToInt(item -> item.getItem().getCount()).sum();
                    expect(helper, 2, here, "emeralds in column " + x + "," + z);
                }
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void movesFluids(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        helper.setBlock(A, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        helper.setBlock(C, Blocks.CAULDRON);
        bind(hub, Selection.single(helper.absolutePos(A)), Face.UP, List.of(send(Matcher.of(Matcher.Type.ANY_FLUID))), List.of());
        bind(hub, Selection.single(helper.absolutePos(C)), Face.UP, List.of(), List.of(receive(Matcher.of(Matcher.Type.ANY_FLUID))));
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.CAULDRON, A);
            helper.assertBlockPresent(Blocks.WATER_CAULDRON, C);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void throughLinkedIcosahedron(GameTestHelper helper) {
        IcosahedronBlockEntity first = hub(helper, new BlockPos(1, 3, 1));
        IcosahedronBlockEntity second = hub(helper, new BlockPos(5, 3, 5));
        barrel(helper, A, new ItemStack(Items.IRON_INGOT, 20));
        barrel(helper, C);
        sender(helper, first, A, anyItemSend());
        bind(first, Selection.link(second.getBlockPos()), Face.LINK, List.of(), List.of(anyItemReceive()));
        receiver(helper, second, C, anyItemReceive());
        helper.succeedWhen(() -> expect(helper, 20, count(helper, C, Items.IRON_INGOT), "through the link"));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void takesFromLinkedIcosahedron(GameTestHelper helper) {
        IcosahedronBlockEntity first = hub(helper, new BlockPos(1, 3, 1));
        IcosahedronBlockEntity second = hub(helper, new BlockPos(5, 3, 5));
        barrel(helper, A);
        barrel(helper, C, new ItemStack(Items.GOLD_INGOT, 9));
        receiver(helper, first, A, anyItemReceive());
        bind(first, Selection.link(second.getBlockPos()), Face.LINK, List.of(anyItemSend()), List.of());
        sender(helper, second, C, anyItemSend());
        helper.succeedWhen(() -> expect(helper, 9, count(helper, A, Items.GOLD_INGOT), "pulled through the link"));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void outOfRangeIsIdle(GameTestHelper helper) {
        IcosahedronBlockEntity hub = hub(helper);
        barrel(helper, A, new ItemStack(Items.COBBLESTONE, 10));
        barrel(helper, C);
        sender(helper, hub, A, anyItemSend());
        // A place far away is not used; it must not stop the rest.
        bind(hub, Selection.single(helper.absolutePos(new BlockPos(3, 1, 200))), Face.UP, List.of(), List.of(anyItemReceive()));
        receiver(helper, hub, C, anyItemReceive());
        helper.succeedWhen(() -> expect(helper, 10, count(helper, C, Items.COBBLESTONE), "near one still works"));
    }
}
