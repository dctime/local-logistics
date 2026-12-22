package dev.locallogistics.client;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Face;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Matcher;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Resource;
import dev.locallogistics.logic.SelectMode;
import dev.locallogistics.logic.Selection;
import dev.locallogistics.logic.Sharing;
import dev.locallogistics.transfer.Flow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static dev.locallogistics.client.TomeScene.center;
import static dev.locallogistics.client.TomeScene.path;
import static dev.locallogistics.client.TomeScene.top;

/** The chapters of the tome: each one a feature, shown on a small and practical build. */
final class TomeScenes {
    static final List<String> IDS = List.of("bind", "modes", "faces", "amounts", "world", "drops", "sharing", "link");
    static final List<Supplier<ItemLike>> ICONS = List.of(LocalLogistics.ICOSAHEDRON_ITEM::get, () -> Items.SPYGLASS,
            () -> Items.FURNACE, () -> Items.COMPARATOR, () -> Items.DIAMOND_PICKAXE, () -> Items.HOPPER, () -> Items.CHEST,
            () -> Items.ENDER_EYE);
    static final List<Supplier<TomeScene>> ALL = List.of(TomeScenes::bind, TomeScenes::modes, TomeScenes::faces,
            TomeScenes::amounts, TomeScenes::world, TomeScenes::drops, TomeScenes::sharing, TomeScenes::link);

    private static final int SINGLE = 0xFF7FD4FF;
    private static final int CONNECTED = 0xFF7DFFB0;
    private static final int REMOTE = 0xFFFFE27A;
    private static final int AREA = 0xFFFFA64D;
    private static final int LINK = 0xFFD070FF;
    private static final int POINTED = 0xFFFF4A4A;
    private static final int ITEM = Resource.ITEM.color;
    private static final int TINT_SEND = 0x90FF9A3D;
    private static final int TINT_RECEIVE = 0x903DC8FF;
    /** The whole face screen fills the page. */
    private static final int[] WHOLE = {0, 0, TomePreview.FACE_WIDTH, TomePreview.FACE_HEIGHT};

    private TomeScenes() {}

    // Helpers -----------------------------------------------------------------------------------------------------

    private static ItemStack stack(Item item) {
        return new ItemStack(item);
    }

    private static Component hud(SelectMode mode, int bound) {
        return Component.translatable("hud.local_logistics.mode", Component.translatable(mode.translationKey()), bound);
    }

    private static Component name(String key) {
        return Component.translatable("tome.local_logistics.name." + key);
    }

    private static AABB box(BlockPos a, BlockPos b) {
        return Selection.area(a, b).box();
    }

    private static void place(TomeScene scene, Map<BlockPos, BlockState> blocks) {
        scene.does(state -> state.blocks.putAll(blocks));
    }

    private static TomeScene.Beam idle(BlockPos hub, BlockPos node) {
        return new TomeScene.Beam(center(hub), center(node), 0, 0, ITEM);
    }

    private static TomeScene.Beam beam(BlockPos hub, BlockPos node, double out, double in, int color) {
        return new TomeScene.Beam(center(hub), center(node), out, in, color);
    }

    private static List<Vec3> via(BlockPos from, BlockPos hub, BlockPos to) {
        return path(center(from), center(hub), center(to));
    }

    /** Where things are on the face screen, from its middle, as the tome draws it. */
    private static double[] faceButton(int index) {
        return new double[]{-139, -68 + 20 * index};
    }

    private static double[] inventorySlot(int index) {
        return new double[]{200, -69 + 18 * index};
    }

    private static double[] listCell(boolean send, int index) {
        return new double[]{-83 + 18 * index, send ? -56 : 10};
    }

    private static double[] backButton() {
        return new double[]{159, -97};
    }

    private static TomeScene press(TomeScene scene, double[] at, boolean right, TomeScene.Gui after) {
        return scene.press(at[0], at[1], right, after);
    }

    private static Entry send(Matcher matcher) {
        return Entry.of(matcher, true);
    }

    private static Entry receive(Matcher matcher) {
        return Entry.of(matcher, false);
    }

    private static Matcher any() {
        return Matcher.of(Matcher.Type.ANY_ITEM);
    }

    /** A network that only lives in the tome. */
    private static final class Net {
        private NetworkConfig config = NetworkConfig.EMPTY;
        private final BlockPos hub;
        private final Map<BlockPos, BlockState> blocks;
        private final List<Flow> flows = new ArrayList<>();

        Net(BlockPos hub, Map<BlockPos, BlockState> blocks) {
            this.hub = hub;
            this.blocks = blocks;
        }

        int bind(Selection selection, String name) {
            config = config.add(selection);
            Node node = dev.locallogistics.J17.last(config.nodes());
            config = config.edit(node.withName(name.isEmpty() ? "" : Component.translatable("tome.local_logistics.name." + name).getString()));
            return node.id();
        }

        Net rules(int id, Face face, List<Entry> send, List<Entry> receive) {
            Node node = config.node(id);
            config = config.edit(node.withRules(face, new FaceRules(send, receive)));
            return this;
        }

        Net sharing(Sharing sharing) {
            config = config.withSharing(sharing);
            return this;
        }

        Net flow(int from, int to, Item item, float perSecond) {
            flows.add(new Flow(from, to, Resource.ITEM, new ItemStack(item), net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(), perSecond, true));
            return this;
        }

        NetworkHandle.Preview handle() {
            return new NetworkHandle.Preview(hub, config, List.copyOf(flows), blocks);
        }
    }

    // 1. Binding and placing ----------------------------------------------------------------------------------------

    private static TomeScene bind() {
        TomeScene scene = new TomeScene("bind", new Vec3(2.5, 1.6, 2.5));
        BlockPos a = new BlockPos(0, 0, 0);
        BlockPos b = new BlockPos(4, 0, 0);
        BlockPos hub = new BlockPos(2, 2, 0);
        Map<BlockPos, BlockState> blocks = Map.of(a, Blocks.BARREL.defaultBlockState(), b, Blocks.CHEST.defaultBlockState());
        place(scene, blocks);
        ItemStack cobble = stack(Items.COBBLESTONE);
        Net net = new Net(hub, blocks);
        int na = net.bind(Selection.single(a), "storage");
        int nb = net.bind(Selection.single(b), "target");
        net.rules(na, Face.UP, List.of(send(any())), List.of()).rules(nb, Face.UP, List.of(), List.of(receive(any())))
                .flow(na, nb, Items.COBBLESTONE, 8);
        scene.does(state -> {
            state.hud = hud(SelectMode.SINGLE, 0);
            state.labels.put(a, new TomeScene.Label(cobble, 32));
            state.names.put(a, name("storage"));
            state.names.put(b, name("target"));
        });
        scene.caption("hold").pause(2.2);
        scene.caption("bind").does(state -> state.sneaking = true);
        scene.rightClick(top(a), state -> {
            state.bound.put("a", new TomeScene.Bound(new AABB(a), SINGLE));
            state.hud = hud(SelectMode.SINGLE, 1);
        });
        scene.rightClick(top(b), state -> {
            state.bound.put("b", new TomeScene.Bound(new AABB(b), SINGLE));
            state.hud = hud(SelectMode.SINGLE, 2);
        }).pause(0.6).does(state -> state.sneaking = false);
        scene.caption("place");
        scene.rightClick(center(hub), state -> {
            state.hub = hub;
            state.main = ItemStack.EMPTY;
            state.hud = null;
            state.beams.put("a", idle(hub, a));
            state.beams.put("b", idle(hub, b));
        }).pause(1.4);
        scene.caption("open");
        scene.rightClick(center(hub), state -> {}).gui(new TomeScene.NetworkGui(net.handle())).pause(3.4).closeGui().pause(0.3);
        scene.caption("flow").does(state -> {
            state.beams.put("a", beam(hub, a, 8, 0, ITEM));
            state.beams.put("b", beam(hub, b, 0, 8, ITEM));
        });
        scene.send(cobble, via(a, hub, b), 8, 0.4, 1.4);
        scene.count(a, cobble, 32, 0, 3.2).count(b, cobble, 0, 32, 3.2, 1.4);
        scene.pause(4.6).does(state -> {
            state.beams.put("a", idle(hub, a));
            state.beams.put("b", idle(hub, b));
        }).pause(1);
        return scene;
    }

    // 2. The four ways of binding -----------------------------------------------------------------------------------

    private static TomeScene modes() {
        TomeScene scene = new TomeScene("modes", new Vec3(1, 2, 2.5));
        BlockPos r1 = new BlockPos(0, 0, 0);
        BlockPos r2 = new BlockPos(1, 0, 0);
        BlockPos r3 = new BlockPos(2, 0, 0);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (BlockPos barrel : List.of(r1, r2, r3)) {
            blocks.put(barrel, Blocks.BARREL.defaultBlockState());
        }
        for (int x = 4; x <= 6; x++) {
            for (int z = 0; z <= 2; z++) {
                blocks.put(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        place(scene, blocks);
        scene.does(state -> state.hud = hud(SelectMode.SINGLE, 0));
        scene.caption("single").does(state -> state.sneaking = true);
        scene.rightClick(top(r1), state -> {
            state.bound.put("s", new TomeScene.Bound(new AABB(r1), SINGLE));
            state.hud = hud(SelectMode.SINGLE, 1);
        }).does(state -> state.sneaking = false).pause(0.8);
        scene.caption("remove").move(top(r1).add(0, 0.2, 0.3), 0.6)
                .does(state -> state.bound.put("s", new TomeScene.Bound(new AABB(r1), POINTED))).pause(0.6)
                .click(0).does(state -> {
                    state.bound.remove("s");
                    state.hud = hud(SelectMode.SINGLE, 0);
                }).pause(0.8);
        scene.caption("connected").does(state -> state.sneaking = true)
                .scroll(true, state -> state.hud = hud(SelectMode.CONNECTED, 0));
        scene.rightClick(top(r2), state -> {
            state.bound.put("c", new TomeScene.Bound(box(r1, r3), CONNECTED));
            state.hud = hud(SelectMode.CONNECTED, 1);
        }).pause(0.8);
        BlockPos air = new BlockPos(5, 2, 1);
        scene.caption("remote").scroll(true, state -> state.hud = hud(SelectMode.REMOTE, 1));
        scene.move(new Vec3(4.2, 2.6, 2.8), 0.9).does(state -> state.ghost = new AABB(air)).pause(0.7);
        scene.click(1).does(state -> {
            state.ghost = null;
            state.bound.put("r", new TomeScene.Bound(new AABB(air), REMOTE));
            state.hud = hud(SelectMode.REMOTE, 2);
        }).pause(0.9);
        BlockPos c1 = new BlockPos(4, 1, 0);
        BlockPos c2 = new BlockPos(6, 1, 2);
        scene.caption("area").scroll(true, state -> state.hud = hud(SelectMode.AREA, 2));
        scene.move(top(c1.below()).add(0, 0.3, 0), 0.8).does(state -> state.ghost = new AABB(c1)).pause(0.3).click(1).pause(0.2);
        scene.later(0.3, state -> state.ghost = box(c1, new BlockPos(5, 1, 1)));
        scene.later(0.7, state -> state.ghost = box(c1, c2));
        scene.move(top(c2.below()).add(0, 0.3, 0), 0.9).pause(0.3).click(1).does(state -> {
            state.ghost = null;
            state.bound.put("a", new TomeScene.Bound(box(c1, c2), AREA));
            state.hud = hud(SelectMode.AREA, 3);
            state.sneaking = false;
        }).pause(1.2);
        scene.caption("end").pause(3);
        return scene;
    }

    // 3. Faces: a furnace that is fed and emptied --------------------------------------------------------------------

    private static TomeScene faces() {
        TomeScene scene = new TomeScene("faces", new Vec3(3, 2.6, 2.5));
        BlockPos in = new BlockPos(0, 0, 0);
        BlockPos furnace = new BlockPos(2, 0, 0);
        BlockPos out = new BlockPos(4, 0, 0);
        BlockPos hub = new BlockPos(2, 2, 1);
        Map<BlockPos, BlockState> blocks = Map.of(in, Blocks.CHEST.defaultBlockState(),
                furnace, Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.SOUTH),
                out, Blocks.CHEST.defaultBlockState());
        place(scene, blocks);
        ItemStack raw = stack(Items.RAW_IRON);
        ItemStack ingot = stack(Items.IRON_INGOT);
        List<ItemStack> inventory = List.of(raw, ingot, stack(Items.COAL));
        Net net = new Net(hub, blocks);
        int nIn = net.bind(Selection.single(in), "ore");
        int nFurnace = net.bind(Selection.single(furnace), "");
        int nOut = net.bind(Selection.single(out), "product");
        net.rules(nIn, Face.UP, List.of(send(any())), List.of()).rules(nOut, Face.UP, List.of(), List.of(receive(any())));
        NetworkHandle.Preview before = net.handle();
        net.rules(nFurnace, Face.UP, List.of(), List.of(receive(Matcher.item(raw))));
        NetworkHandle.Preview withUp = net.handle();
        net.rules(nFurnace, Face.DOWN, List.of(send(Matcher.item(ingot))), List.of());
        NetworkHandle.Preview withDown = net.handle();
        scene.does(state -> {
            state.hub = hub;
            state.main = ItemStack.EMPTY;
            state.labels.put(in, new TomeScene.Label(raw, 16));
            state.names.put(in, name("ore"));
            state.names.put(out, name("product"));
            for (BlockPos pos : List.of(in, furnace, out)) {
                state.beams.put(pos.toShortString(), idle(hub, pos));
            }
        });
        scene.caption("intro").pause(2.4);
        scene.caption("open").rightClick(center(hub), state -> {}).gui(new TomeScene.NetworkGui(before)).pause(1.2);
        scene.press(-102, -6, false, new TomeScene.FaceGui(before, nFurnace, Face.UP, true, inventory, WHOLE)).pause(0.6);
        scene.caption("up");
        press(scene, listCell(false, 0), false, new TomeScene.FaceGui(before, nFurnace, Face.UP, false, inventory, WHOLE));
        press(scene, inventorySlot(0), false, new TomeScene.FaceGui(withUp, nFurnace, Face.UP, false, inventory, WHOLE)).pause(1.2);
        scene.caption("down");
        press(scene, faceButton(5), false, new TomeScene.FaceGui(withUp, nFurnace, Face.DOWN, true, inventory, WHOLE));
        press(scene, inventorySlot(1), false, new TomeScene.FaceGui(withDown, nFurnace, Face.DOWN, true, inventory, WHOLE)).pause(1.4);
        scene.closeGui().pause(0.3);
        scene.caption("flow").does(state -> {
            state.tints.add(new TomeScene.Tint(furnace, Direction.UP, TINT_RECEIVE));
            state.tints.add(new TomeScene.Tint(furnace, Direction.DOWN, TINT_SEND));
            state.beams.put(in.toShortString(), beam(hub, in, 2, 0, Resource.ITEM.color));
            state.beams.put(furnace.toShortString(), beam(hub, furnace, 2, 2, 0xFFE0E0E0));
            state.beams.put(out.toShortString(), beam(hub, out, 0, 2, 0xFFE0E0E0));
        });
        scene.send(raw, via(in, hub, furnace), 6, 0.6, 1.4);
        scene.send(ingot, via(furnace, hub, out), 6, 0.6, 1.4, 2.2);
        scene.count(in, raw, 16, 10, 3.6).count(out, ingot, 0, 6, 3.6, 3.6);
        scene.pause(7.2);
        return scene;
    }

    // 4. Amounts: fill up to, keep back, and the entry window ------------------------------------------------------

    private static TomeScene amounts() {
        TomeScene scene = new TomeScene("amounts", new Vec3(2, 2.6, 2.5));
        BlockPos coal = new BlockPos(0, 0, 0);
        BlockPos furnace = new BlockPos(3, 0, 0);
        BlockPos spare = new BlockPos(3, 0, 3);
        BlockPos hub = new BlockPos(1, 3, 2);
        Map<BlockPos, BlockState> blocks = Map.of(coal, Blocks.CHEST.defaultBlockState(),
                furnace, Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.EAST),
                spare, Blocks.BARREL.defaultBlockState());
        place(scene, blocks);
        ItemStack coalStack = stack(Items.COAL);
        List<ItemStack> inventory = List.of(coalStack, stack(Items.CHARCOAL));
        Net net = new Net(hub, blocks);
        int nCoal = net.bind(Selection.single(coal), "coal");
        int nFurnace = net.bind(Selection.single(furnace), "");
        int nSpare = net.bind(Selection.single(spare), "spare");
        net.rules(nCoal, Face.UP, List.of(send(any())), List.of());
        net.rules(nFurnace, Face.NORTH, List.of(), List.of(receive(Matcher.item(coalStack))));
        NetworkHandle.Preview fuel = net.handle();
        net.rules(nFurnace, Face.NORTH, List.of(), List.of(receive(Matcher.item(coalStack)).withAmount(8)));
        net.rules(nSpare, Face.UP, List.of(), List.of(receive(any())));
        NetworkHandle.Preview keep = net.handle();
        scene.does(state -> {
            state.hub = hub;
            state.main = ItemStack.EMPTY;
            state.labels.put(coal, new TomeScene.Label(coalStack, 64));
            state.names.put(coal, name("coal"));
            state.names.put(spare, name("spare"));
            for (BlockPos pos : List.of(coal, furnace)) {
                state.beams.put(pos.toShortString(), idle(hub, pos));
            }
        });
        TomeScene.FaceGui furnaceSide = new TomeScene.FaceGui(fuel, nFurnace, Face.NORTH, false, inventory, WHOLE);
        scene.caption("fill").rightClick(center(hub), state -> {}).gui(furnaceSide).pause(1.2);
        press(scene, listCell(false, 0), true, new TomeScene.EntryGui(furnaceSide, false, 0, "", null)).pause(0.6);
        scene.gui(new TomeScene.EntryGui(furnaceSide, false, 0, "8", null)).pause(1.6);
        scene.caption("fill_explain").pause(2.2).closeGui().pause(0.3);
        scene.does(state -> {
            state.beams.put(coal.toShortString(), beam(hub, coal, 1, 0, ITEM));
            state.beams.put(furnace.toShortString(), beam(hub, furnace, 0, 1, ITEM));
            state.tints.add(new TomeScene.Tint(furnace, Direction.NORTH, TINT_RECEIVE));
        });
        scene.send(coalStack, via(coal, hub, furnace), 8, 0.3, 1.3);
        scene.count(coal, coalStack, 64, 56, 2.4).count(furnace, coalStack, 0, 8, 2.4, 1.3);
        scene.pause(4).caption("fill_done").does(state -> state.beams.put(furnace.toShortString(), idle(hub, furnace))).pause(2.4);

        TomeScene.FaceGui coalTop = new TomeScene.FaceGui(keep, nCoal, Face.UP, true, inventory, WHOLE);
        scene.caption("keep").does(state -> state.beams.put(spare.toShortString(), idle(hub, spare)))
                .rightClick(center(hub), state -> {}).gui(coalTop).pause(1);
        press(scene, listCell(true, 0), true, new TomeScene.EntryGui(coalTop, true, 0, "0", null)).pause(0.5);
        scene.gui(new TomeScene.EntryGui(coalTop, true, 0, "16", null)).pause(1.6);
        scene.caption("keep_explain").pause(2.2).closeGui().pause(0.3);
        scene.does(state -> {
            state.beams.put(coal.toShortString(), beam(hub, coal, 6, 0, ITEM));
            state.beams.put(spare.toShortString(), beam(hub, spare, 0, 6, ITEM));
        });
        scene.send(coalStack, via(coal, hub, spare), 10, 0.25, 1.3);
        scene.count(coal, coalStack, 56, 16, 2.6).count(spare, coalStack, 0, 40, 2.6, 1.3);
        scene.pause(4.2).caption("keep_done").does(state -> {
            state.beams.put(coal.toShortString(), idle(hub, coal));
            state.beams.put(spare.toShortString(), idle(hub, spare));
        }).pause(2.4);

        scene.caption("modes").rightClick(center(hub), state -> {}).gui(coalTop).pause(0.6);
        press(scene, listCell(true, 0), true, new TomeScene.EntryGui(coalTop, true, 0, "16", null)).pause(0.6);
        scene.press(82, -71, false, new TomeScene.EntryGui(coalTop, true, 0, "16", Matcher.Type.ITEM_TAG)).pause(2.6);
        scene.caption("slots").pause(3).closeGui().pause(0.5);
        return scene;
    }

    // 5. The world as a chest ---------------------------------------------------------------------------------------

    private static TomeScene world() {
        TomeScene scene = new TomeScene("world", new Vec3(2, 2.6, 3));
        BlockPos chest = new BlockPos(5, 0, 0);
        BlockPos dirtChest = new BlockPos(5, 0, 3);
        BlockPos hub = new BlockPos(3, 2, 2);
        List<BlockPos> stones = List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(2, 0, 0));
        List<BlockPos> places = List.of(new BlockPos(0, 0, 3), new BlockPos(1, 0, 3), new BlockPos(2, 0, 3));
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        stones.forEach(pos -> blocks.put(pos, Blocks.STONE.defaultBlockState()));
        blocks.put(chest, Blocks.CHEST.defaultBlockState());
        blocks.put(dirtChest, Blocks.BARREL.defaultBlockState());
        place(scene, blocks);
        ItemStack cobble = stack(Items.COBBLESTONE);
        ItemStack dirt = stack(Items.DIRT);
        Net net = new Net(hub, blocks);
        int nStones = net.bind(Selection.area(stones.get(0), dev.locallogistics.J17.last(stones)), "quarry");
        net.rules(nStones, Face.WORLD, List.of(send(any())), List.of());
        scene.does(state -> {
            state.hub = hub;
            state.main = ItemStack.EMPTY;
            state.bound.put("q", new TomeScene.Bound(box(stones.get(0), dev.locallogistics.J17.last(stones)), AREA));
            state.beams.put("q", new TomeScene.Beam(center(hub), center(stones.get(1)), 0, 0, ITEM));
            state.beams.put("c", idle(hub, chest));
            state.names.put(chest, name("chest"));
        });
        scene.caption("intro").pause(2.4);
        scene.caption("face").rightClick(center(hub), state -> {})
                .gui(new TomeScene.FaceGui(net.handle(), nStones, Face.WORLD, true, List.of(), WHOLE)).pause(2.8).closeGui().pause(0.3);
        scene.caption("break").does(state -> {
            state.beams.put("q", new TomeScene.Beam(center(hub), center(stones.get(1)), 1.5, 0, ITEM));
            state.beams.put("c", beam(hub, chest, 0, 1.5, ITEM));
        });
        for (int i = 0; i < stones.size(); i++) {
            BlockPos stone = stones.get(i);
            scene.later(0.6 + i * 0.9, state -> state.blocks.remove(stone));
            scene.send(cobble, via(stone, hub, chest), 1, 0, 1.4, 0.6 + i * 0.9);
            scene.count(chest, cobble, i, i + 1, 0.01, 2.0 + i * 0.9);
        }
        scene.pause(4.6).does(state -> {
            state.beams.put("q", new TomeScene.Beam(center(hub), center(stones.get(1)), 0, 0, ITEM));
            state.beams.put("c", idle(hub, chest));
        });
        scene.caption("place").does(state -> {
            state.bound.put("p", new TomeScene.Bound(box(places.get(0), dev.locallogistics.J17.last(places)), REMOTE));
            state.beams.put("p", new TomeScene.Beam(center(hub), center(places.get(1)), 0, 0, ITEM));
            state.beams.put("d", idle(hub, dirtChest));
            state.labels.put(dirtChest, new TomeScene.Label(dirt, 3));
        }).pause(1.6);
        scene.does(state -> {
            state.beams.put("p", new TomeScene.Beam(center(hub), center(places.get(1)), 0, 1.5, ITEM));
            state.beams.put("d", beam(hub, dirtChest, 1.5, 0, ITEM));
        });
        for (int i = 0; i < places.size(); i++) {
            BlockPos target = places.get(i);
            scene.send(dirt, via(dirtChest, hub, target), 1, 0, 1.4, i * 0.9);
            scene.later(1.4 + i * 0.9, state -> state.blocks.put(target, Blocks.DIRT.defaultBlockState()));
            scene.count(dirtChest, dirt, 3 - i, 2 - i, 0.01, i * 0.9);
        }
        scene.pause(4.4).caption("end").pause(3);
        return scene;
    }

    // 6. Items on the ground ----------------------------------------------------------------------------------------

    private static TomeScene drops() {
        TomeScene scene = new TomeScene("drops", new Vec3(2, 2.6, 3));
        BlockPos chest = new BlockPos(5, 0, 1);
        BlockPos hub = new BlockPos(4, 2, 3);
        BlockPos breadChest = new BlockPos(5, 0, 4);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 4; z++) {
                blocks.put(new BlockPos(x, 0, z), z <= 2 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        blocks.put(chest, Blocks.CHEST.defaultBlockState());
        blocks.put(breadChest, Blocks.BARREL.defaultBlockState());
        place(scene, blocks);
        List<Vec3> lying = List.of(new Vec3(0.4, 1.1, 0.5), new Vec3(1.6, 1.1, 1.2), new Vec3(2.3, 1.1, 0.4), new Vec3(1.0, 1.1, 2.3));
        List<ItemStack> loot = List.of(stack(Items.BONE), stack(Items.ROTTEN_FLESH), stack(Items.ARROW), stack(Items.STRING));
        AABB pickup = box(new BlockPos(0, 1, 0), new BlockPos(2, 2, 2));
        AABB dropArea = box(new BlockPos(0, 1, 3), new BlockPos(2, 1, 4));
        scene.does(state -> {
            state.hub = hub;
            state.main = ItemStack.EMPTY;
            for (int i = 0; i < lying.size(); i++) {
                state.ground.put(lying.get(i), loot.get(i));
            }
            state.bound.put("p", new TomeScene.Bound(pickup, AREA));
            state.beams.put("p", new TomeScene.Beam(center(hub), pickup.getCenter(), 0, 0, ITEM));
            state.beams.put("c", idle(hub, chest));
            state.names.put(chest, name("chest"));
        });
        scene.caption("pickup").pause(2.4);
        scene.does(state -> {
            state.beams.put("p", new TomeScene.Beam(center(hub), pickup.getCenter(), 2, 0, ITEM));
            state.beams.put("c", beam(hub, chest, 0, 2, ITEM));
        });
        for (int i = 0; i < lying.size(); i++) {
            Vec3 at = lying.get(i);
            scene.later(0.2 + i * 0.5, state -> state.ground.remove(at));
            scene.send(loot.get(i), path(at, center(hub), center(chest)), 1, 0, 1.4, 0.2 + i * 0.5);
        }
        scene.pause(3.8).does(state -> {
            state.beams.put("p", new TomeScene.Beam(center(hub), pickup.getCenter(), 0, 0, ITEM));
            state.beams.put("c", idle(hub, chest));
        });
        ItemStack bread = stack(Items.BREAD);
        scene.caption("drop").does(state -> {
            state.bound.put("d", new TomeScene.Bound(dropArea, REMOTE));
            state.beams.put("d", new TomeScene.Beam(center(hub), dropArea.getCenter(), 0, 0, ITEM));
            state.beams.put("b", idle(hub, breadChest));
            state.labels.put(breadChest, new TomeScene.Label(bread, 4));
        }).pause(1.4);
        scene.does(state -> {
            state.beams.put("d", new TomeScene.Beam(center(hub), dropArea.getCenter(), 0, 2, ITEM));
            state.beams.put("b", beam(hub, breadChest, 2, 0, ITEM));
        });
        for (int i = 0; i < 4; i++) {
            Vec3 at = new Vec3(0.5 + i * 0.6, 1.1, 3.6 + (i % 2) * 0.6);
            scene.send(bread, path(center(breadChest), center(hub), at), 1, 0, 1.4, i * 0.5);
            scene.later(1.4 + i * 0.5, state -> state.ground.put(at, bread));
            scene.count(breadChest, bread, 4 - i, 3 - i, 0.01, i * 0.5);
        }
        scene.pause(4).caption("end").pause(3.2);
        return scene;
    }

    // 7. Sharing between several receivers ---------------------------------------------------------------------------

    private static TomeScene sharing() {
        TomeScene scene = new TomeScene("sharing", new Vec3(3, 3, 3));
        BlockPos source = new BlockPos(0, 0, 2);
        BlockPos near = new BlockPos(2, 0, 2);
        BlockPos far1 = new BlockPos(6, 0, 0);
        BlockPos far2 = new BlockPos(6, 0, 4);
        BlockPos hub = new BlockPos(3, 2, 2);
        Map<BlockPos, BlockState> blocks = Map.of(source, Blocks.CHEST.defaultBlockState(), near, Blocks.BARREL.defaultBlockState(),
                far1, Blocks.BARREL.defaultBlockState(), far2, Blocks.BARREL.defaultBlockState());
        place(scene, blocks);
        ItemStack ingot = stack(Items.IRON_INGOT);
        List<BlockPos> receivers = List.of(near, far1, far2);
        scene.does(state -> {
            state.hub = hub;
            state.main = ItemStack.EMPTY;
            state.names.put(source, name("source"));
            state.beams.put("s", idle(hub, source));
            receivers.forEach(pos -> state.beams.put(pos.toShortString(), idle(hub, pos)));
        });
        int[][] splits = {{12, 0, 0}, {4, 4, 4}, {2, 2, 2}};
        String[] keys = {"nearest", "even", "strict"};
        for (int round = 0; round < 3; round++) {
            int[] split = splits[round];
            int total = split[0] + split[1] + split[2];
            int finalRound = round;
            scene.caption(keys[round]).does(state -> {
                state.labels.clear();
                state.labels.put(source, new TomeScene.Label(ingot, 12));
                receivers.forEach(pos -> state.labels.put(pos, new TomeScene.Label(ingot, 0)));
                if (finalRound == 2) {
                    state.names.put(near, name("fill_two"));
                }
            }).pause(1.4);
            scene.does(state -> {
                state.beams.put("s", beam(hub, source, total, 0, ITEM));
                for (int i = 0; i < 3; i++) {
                    state.beams.put(receivers.get(i).toShortString(), beam(hub, receivers.get(i), 0, split[i], ITEM));
                }
            });
            scene.count(source, ingot, 12, 12 - total, 2.4);
            for (int i = 0; i < 3; i++) {
                if (split[i] > 0) {
                    scene.send(ingot, via(source, hub, receivers.get(i)), Math.min(split[i], 6), 2.4 / Math.min(split[i], 6), 1.4);
                    scene.count(receivers.get(i), ingot, 0, split[i], 2.4, 1.4);
                }
            }
            scene.pause(4.4).does(state -> {
                state.beams.put("s", idle(hub, source));
                receivers.forEach(pos -> state.beams.put(pos.toShortString(), idle(hub, pos)));
            }).pause(0.6);
        }
        Net net = new Net(hub, blocks);
        int nSource = net.bind(Selection.single(source), "source");
        int nNear = net.bind(Selection.single(near), "");
        int nFar1 = net.bind(Selection.single(far1), "");
        int nFar2 = net.bind(Selection.single(far2), "");
        net.rules(nSource, Face.UP, List.of(send(any())), List.of());
        for (int id : new int[]{nNear, nFar1, nFar2}) {
            net.rules(id, Face.UP, List.of(), List.of(receive(any())));
        }
        net.flow(nSource, nNear, Items.IRON_INGOT, 4).flow(nSource, nFar1, Items.IRON_INGOT, 4).flow(nSource, nFar2, Items.IRON_INGOT, 4);
        NetworkHandle.Preview strict = net.sharing(Sharing.STRICT).handle();
        NetworkHandle.Preview even = net.sharing(Sharing.EVEN).handle();
        scene.caption("panel").rightClick(center(hub), state -> {}).gui(new TomeScene.NetworkGui(strict)).pause(0.8);
        scene.press(101, -83, false, new TomeScene.NetworkGui(even)).pause(1.4);
        scene.point(90, -40, 0.8).pause(3).closeGui().pause(0.5);
        return scene;
    }

    // 8. Linking another icosahedron --------------------------------------------------------------------------------

    private static TomeScene link() {
        TomeScene scene = new TomeScene("link", new Vec3(1, 2.8, 2.5));
        BlockPos a = new BlockPos(0, 0, 0);
        BlockPos b = new BlockPos(8, 0, 0);
        BlockPos first = new BlockPos(2, 3, 2);
        BlockPos second = new BlockPos(7, 3, 2);
        Map<BlockPos, BlockState> blocks = Map.of(a, Blocks.CHEST.defaultBlockState(), b, Blocks.CHEST.defaultBlockState());
        place(scene, blocks);
        ItemStack gold = stack(Items.GOLD_INGOT);
        Net net = new Net(first, blocks);
        int nA = net.bind(Selection.single(a), "mine");
        int nLink = net.bind(Selection.link(second), "");
        net.rules(nA, Face.UP, List.of(send(any())), List.of()).rules(nLink, Face.LINK, List.of(), List.of(receive(any())));
        scene.does(state -> {
            state.secondHub = second;
            state.labels.put(a, new TomeScene.Label(gold, 24));
            state.bound.put("a", new TomeScene.Bound(new AABB(a), SINGLE));
            state.beams.put("b", new TomeScene.Beam(center(second), center(b), 0, 0, ITEM));
            state.names.put(a, name("mine"));
            state.names.put(b, name("base"));
            state.hud = hud(SelectMode.SINGLE, 1);
        });
        scene.caption("intro").pause(2.4);
        scene.caption("bind").does(state -> state.sneaking = true);
        scene.rightClick(center(second).add(0, 0.2, 0), state -> {
            state.bound.put("l", new TomeScene.Bound(new AABB(second).deflate(0.2), LINK));
            state.hud = hud(SelectMode.SINGLE, 2);
        }).does(state -> state.sneaking = false).pause(0.6);
        scene.rightClick(center(first), state -> {
            state.hub = first;
            state.main = ItemStack.EMPTY;
            state.hud = null;
            state.bound.clear();
            state.beams.put("a", idle(first, a));
            state.beams.put("l", new TomeScene.Beam(center(first), center(second), 0, 0, ITEM));
        }).pause(1);
        scene.caption("face").rightClick(center(first), state -> {})
                .gui(new TomeScene.FaceGui(net.handle(), nLink, Face.LINK, false, List.of(), WHOLE)).pause(3).closeGui().pause(0.3);
        scene.caption("flow").does(state -> {
            state.beams.put("a", beam(first, a, 3, 0, ITEM));
            state.beams.put("l", new TomeScene.Beam(center(first), center(second), 0, 3, ITEM));
            state.beams.put("b", new TomeScene.Beam(center(second), center(b), 0, 3, ITEM));
        });
        scene.send(gold, path(center(a), center(first), center(second), center(b)), 8, 0.4, 2.2);
        scene.count(a, gold, 24, 0, 3.6).count(b, gold, 0, 24, 3.6, 2.2);
        scene.pause(6).caption("end").pause(3.4);
        return scene;
    }}
