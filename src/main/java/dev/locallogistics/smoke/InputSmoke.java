package dev.locallogistics.smoke;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.client.FaceScreen;
import dev.locallogistics.client.NetworkScreen;
import dev.locallogistics.compat.JeiCompat;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.core.Selector;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Face;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.SelectMode;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntSupplier;
import mezz.jei.api.constants.VanillaTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Development only, never in the jar: with "input" in smoke.flag, plays the mod through the game's own
 * keyboard and mouse handlers (the ones the window calls), checks what happened on the server and photographs it.
 */
@EventBusSubscriber(modid = LocalLogistics.MOD_ID, value = Dist.CLIENT)
public final class InputSmoke {
    static final String WORLD = "dl_input";
    private static int stage;
    private static int wait;
    private static final Deque<IntSupplier> STEPS = new ArrayDeque<>();
    private static final List<String> REPORT = new ArrayList<>();
    private static BlockPos base;
    private static BlockPos barrel;
    private static BlockPos chest;
    private static BlockPos stone;
    private static BlockPos hub;
    private static double[] found;

    private InputSmoke() {}

    static boolean wanted(File flag) {
        try {
            return Files.readString(flag.toPath()).trim().startsWith("input");
        } catch (IOException e) {
            return false;
        }
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void log(String text) {
        REPORT.add(text);
        LocalLogistics.LOGGER_SMOKE.accept("INPUT " + text);
    }

    private static void check(boolean ok, String what) {
        log((ok ? "PASS " : "FAIL ") + what);
    }

    // The game's own input handlers, called the way the window calls them.

    private static Object call(String name, Class<?>[] types, Object... args) {
        try {
            Method method = MouseHandler.class.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(mc().mouseHandler, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long window() {
        return mc().getWindow().getWindow();
    }

    private static void key(int key, boolean down) {
        mc().keyboardHandler.keyPress(window(), key, GLFW.glfwGetKeyScancode(key), down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
    }

    private static void button(int button, boolean down) {
        call("onPress", new Class<?>[]{long.class, int.class, int.class, int.class}, window(), button, down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
    }

    private static void wheel(double amount) {
        call("onScroll", new Class<?>[]{long.class, double.class, double.class}, window(), 0.0, amount);
    }

    /** To a place on the screen, in the units screens use. */
    private static void pointer(double x, double y) {
        double scale = (double) mc().getWindow().getScreenWidth() / mc().getWindow().getGuiScaledWidth();
        call("onMove", new Class<?>[]{long.class, double.class, double.class}, window(), x * scale, y * scale);
    }

    private static void aim(Vec3 target) {
        LocalPlayer player = mc().player;
        Vec3 d = target.subtract(player.getEyePosition());
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.yHeadRot = yaw;
        player.yHeadRotO = yaw;
    }

    private static <T> T server(Function<MinecraftServer, T> read) {
        MinecraftServer server = mc().getSingleplayerServer();
        return server.submit(() -> read.apply(server)).join();
    }

    private static ItemStack held() {
        return server(s -> s.getPlayerList().getPlayers().get(0).getMainHandItem().copy());
    }

    private static NetworkConfig heldConfig() {
        return Selector.config(held());
    }

    private static SelectMode heldMode() {
        return Selector.mode(held());
    }

    private static NetworkConfig hubConfig() {
        return server(s -> s.overworld().getBlockEntity(hub) instanceof IcosahedronBlockEntity entity ? entity.config() : null);
    }

    private static int count(BlockPos at) {
        return server(s -> s.overworld().getBlockEntity(at) instanceof BaseContainerBlockEntity box ? box.countItem(Items.COBBLESTONE) : -1);
    }

    private static void shoot(String name) {
        Screenshot.grab(mc().gameDirectory, name, mc().getMainRenderTarget(), message -> {});
    }

    // Small helpers that queue steps; each returns how many ticks to wait after it.

    private static void then(int ticks, Runnable action) {
        STEPS.add(() -> {
            action.run();
            return ticks;
        });
    }

    private static void rightClick() {
        then(1, () -> button(GLFW.GLFW_MOUSE_BUTTON_RIGHT, true));
        then(6, () -> button(GLFW.GLFW_MOUSE_BUTTON_RIGHT, false));
    }

    private static void leftClick() {
        then(1, () -> button(GLFW.GLFW_MOUSE_BUTTON_LEFT, true));
        then(6, () -> button(GLFW.GLFW_MOUSE_BUTTON_LEFT, false));
    }

    private static void scrollTo(SelectMode wanted) {
        for (int i = 0; i < 4; i++) {
            STEPS.add(() -> {
                if (heldMode() != wanted) {
                    wheel(-1);
                }
                return 4;
            });
        }
        then(0, () -> check(heldMode() == wanted, "shift+scroll reaches " + wanted + " (now " + heldMode() + ")"));
    }

    private static Vec3 center(BlockPos pos) {
        return Vec3.atCenterOf(pos);
    }

    private static int indexOf(BlockPos pos) {
        List<Node> nodes = hubConfig().nodes();
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).selection().contains(pos)) {
                return i;
            }
        }
        return -1;
    }

    /** Clicks the row of a place in the list on the right of the network screen. */
    private static void openPlace(BlockPos pos) {
        STEPS.add(() -> {
            NetworkScreen screen = (NetworkScreen) mc().screen;
            int index = indexOf(pos);
            int x = screen.width - 196 - 8 + 40;
            int nodeTop = 58 + (screen.height - 16 - 58) / 2 + 4;
            pointer(x, nodeTop + 12 + index * 12 + 6);
            return 2;
        });
        leftClick();
        then(4, () -> check(mc().screen instanceof FaceScreen, "clicking a row opens the face screen"));
    }

    private static void typeText(String text) {
        for (char c : text.toCharArray()) {
            try {
                Method method = net.minecraft.client.KeyboardHandler.class.getDeclaredMethod("charTyped", long.class, int.class, int.class);
                method.setAccessible(true);
                method.invoke(mc().keyboardHandler, window(), (int) c, 0);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Finds an item in the JEI list by moving over it and drags it to where target says. */
    private static void drag(String filter, net.minecraft.world.item.Item item, java.util.function.Supplier<Rect2i> target, String shot) {
        then(15, () -> JeiCompat.runtime.getIngredientFilter().setFilterText(filter));
        STEPS.add(() -> {
            found = null;
            int width = mc().screen.width;
            int height = mc().screen.height;
            for (int x = width - 4; x > width - 220 && found == null; x -= 3) {
                for (int y = 4; y < height - 4 && found == null; y += 3) {
                    pointer(x, y);
                    ItemStack under = JeiCompat.runtime.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
                    if (under != null && under.is(item)) {
                        found = new double[]{x, y};
                    }
                }
            }
            check(found != null, filter + " shows in the JEI list");
            return 2;
        });
        STEPS.add(() -> {
            if (found != null) {
                pointer(found[0], found[1]);
                button(GLFW.GLFW_MOUSE_BUTTON_LEFT, true);
            }
            return 2;
        });
        for (int i = 1; i <= 8; i++) {
            int part = i;
            STEPS.add(() -> {
                Rect2i area = target.get();
                if (found != null && area != null) {
                    pointer(found[0] + (area.getX() + 8 - found[0]) * part / 8, found[1] + (area.getY() + 8 - found[1]) * part / 8);
                }
                return 1;
            });
        }
        then(2, () -> shoot(shot));
        then(8, () -> button(GLFW.GLFW_MOUSE_BUTTON_LEFT, false));
    }

    private static void clickAt(double x, double y, int which) {
        then(1, () -> {
            pointer(x, y);
            button(which, true);
        });
        then(5, () -> button(which, false));
    }

    private static void clickAt(java.util.function.Supplier<double[]> where, int which) {
        STEPS.add(() -> {
            double[] at = where.get();
            pointer(at[0], at[1]);
            button(which, true);
            return 1;
        });
        then(5, () -> button(which, false));
    }

    /** Looks for cobblestone in the JEI list by moving over it, then drags it onto a list of the face screen. */
    private static void dragCobblestone(boolean send) {
        then(15, () -> JeiCompat.runtime.getIngredientFilter().setFilterText("cobblestone"));
        STEPS.add(() -> {
            FaceScreen screen = (FaceScreen) mc().screen;
            found = null;
            for (int x = screen.width - 4; x > screen.left() + FaceScreen.WIDTH && found == null; x -= 3) {
                for (int y = 4; y < screen.height - 4 && found == null; y += 3) {
                    pointer(x, y);
                    ItemStack under = JeiCompat.runtime.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
                    if (under != null && under.is(Items.COBBLESTONE)) {
                        found = new double[]{x, y};
                    }
                }
            }
            check(found != null, "cobblestone shows in the JEI list next to the face screen");
            return 2;
        });
        STEPS.add(() -> {
            if (found != null) {
                pointer(found[0], found[1]);
                button(GLFW.GLFW_MOUSE_BUTTON_LEFT, true);
            }
            return 2;
        });
        for (int i = 1; i <= 8; i++) {
            int part = i;
            STEPS.add(() -> {
                if (found != null) {
                    Rect2i area = ((FaceScreen) mc().screen).listArea(send);
                    double tx = area.getX() + 30;
                    double ty = area.getY() + 10;
                    pointer(found[0] + (tx - found[0]) * part / 8, found[1] + (ty - found[1]) * part / 8);
                }
                return 1;
            });
        }
        then(2, () -> shoot(send ? "input_4_dragging.png" : "input_6_dragging.png"));
        then(8, () -> button(GLFW.GLFW_MOUSE_BUTTON_LEFT, false));
    }

    private static boolean hasCobblestone(BlockPos pos, boolean send) {
        int index = indexOf(pos);
        if (index < 0) {
            return false;
        }
        for (Entry entry : hubConfig().nodes().get(index).rules(Face.UP).list(send)) {
            if (entry.matcher().test(new ItemStack(Items.COBBLESTONE))) {
                return true;
            }
        }
        return false;
    }

    private static void plan() {
        // Bind with shift and right-click, the way a player does.
        then(3, () -> aim(center(barrel)));
        then(3, () -> key(GLFW.GLFW_KEY_LEFT_SHIFT, true));
        rightClick();
        then(0, () -> check(heldConfig().nodes().size() == 1 && heldConfig().nodes().get(0).selection().contains(barrel),
                "shift+right-click binds the barrel (single)"));
        // The wheel goes round all four modes.
        List<SelectMode> seen = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            then(4, () -> wheel(-1));
            then(0, () -> seen.add(heldMode()));
        }
        then(0, () -> check(seen.size() == 4 && seen.stream().distinct().count() == 4 && dev.locallogistics.J17.last(seen) == SelectMode.SINGLE,
                "shift+scroll goes through all four modes and back: " + seen));
        // Touching stone, one click.
        scrollTo(SelectMode.CONNECTED);
        then(3, () -> aim(center(stone)));
        rightClick();
        then(0, () -> check(heldConfig().nodes().size() == 2 && dev.locallogistics.J17.last(heldConfig().nodes()).selection().size() == 3,
                "connected mode binds the three touching stones in one click"));
        // A place in the air.
        scrollTo(SelectMode.REMOTE);
        then(4, () -> aim(center(base.offset(1, 5, 3))));
        rightClick();
        then(0, () -> {
            NetworkConfig config = heldConfig();
            boolean ok = config.nodes().size() == 3 && dev.locallogistics.J17.last(config.nodes()).selection().box().minY > base.getY();
            check(ok, "remote mode binds a place in the air: " + (config.nodes().isEmpty() ? "-" : dev.locallogistics.J17.last(config.nodes()).selection().box()));
        });
        // Two corners make an area.
        scrollTo(SelectMode.AREA);
        then(4, () -> aim(center(base.offset(-3, 4, 4))));
        rightClick();
        then(0, () -> check(LocalLogistics.CORNER.has(held()), "area mode: the first click keeps a corner"));
        then(4, () -> aim(center(base.offset(-1, 6, 6))));
        rightClick();
        then(0, () -> check(heldConfig().nodes().size() == 4 && dev.locallogistics.J17.last(heldConfig().nodes()).selection().size() > 1,
                "area mode: the second click binds the box between (" + dev.locallogistics.J17.last(heldConfig().nodes()).selection().size() + " blocks)"));
        then(4, () -> aim(center(barrel).add(0, 0.2, 0)));
        then(2, () -> shoot("input_1_bound.png"));
        // A left-click lets go of the place pointed at.
        leftClick();
        then(0, () -> check(heldConfig().nodes().size() == 3 && heldConfig().nodes().stream().noneMatch(n -> n.selection().contains(barrel)),
                "left-click unbinds the barrel it points at"));
        // Bind barrel and chest again and put the icosahedron down.
        scrollTo(SelectMode.SINGLE);
        then(3, () -> aim(center(barrel)));
        rightClick();
        then(3, () -> aim(center(chest)));
        rightClick();
        then(0, () -> check(heldConfig().nodes().size() == 5, "barrel and chest bound again (5 places)"));
        then(3, () -> key(GLFW.GLFW_KEY_LEFT_SHIFT, false));
        then(3, () -> aim(new Vec3(hub.getX() + 0.5, hub.getY() - 0.4, hub.getZ() + 0.5)));
        rightClick();
        then(0, () -> {
            NetworkConfig config = hubConfig();
            check(config != null && config.nodes().size() == 5, "right-click puts the icosahedron down, carrying its 5 places");
        });
        // Right-click it: the network screen.
        then(3, () -> aim(center(hub)));
        rightClick();
        then(10, () -> check(mc().screen instanceof NetworkScreen, "right-clicking the placed icosahedron opens its screen"));
        then(2, () -> shoot("input_2_network.png"));
        // Barrel: cobblestone from JEI to send.
        openPlace(barrel);
        then(2, () -> shoot("input_3_face.png"));
        dragCobblestone(true);
        then(0, () -> check(hasCobblestone(barrel, true), "dragging cobblestone from JEI puts it on the barrel's send list"));
        then(2, () -> shoot("input_5_dropped.png"));
        then(1, () -> key(GLFW.GLFW_KEY_ESCAPE, true));
        then(5, () -> key(GLFW.GLFW_KEY_ESCAPE, false));
        then(0, () -> check(mc().screen instanceof NetworkScreen, "escape goes back to the network screen"));
        // Chest: cobblestone from JEI to receive.
        openPlace(chest);
        dragCobblestone(false);
        then(0, () -> check(hasCobblestone(chest, false), "dragging cobblestone from JEI puts it on the chest's receive list"));
        then(1, () -> key(GLFW.GLFW_KEY_ESCAPE, true));
        then(5, () -> key(GLFW.GLFW_KEY_ESCAPE, false));
        then(60, () -> shoot("input_7_network_flowing.png"));
        // Pointing at a flow lights its line and both ends; pointing at a place shows its tooltip above the blocks.
        then(1, () -> pointer(mc().screen.width - 196 - 8 + 60, 58 + 12 + 6));
        then(3, () -> check(((NetworkScreen) mc().screen).view().focusFlow != null, "pointing at a flow row lights its line"));
        then(0, () -> shoot("input_7b_flow_lit.png"));
        STEPS.add(() -> {
            NetworkScreen screen = (NetworkScreen) mc().screen;
            Node target = hubConfig().nodes().stream().filter(n -> n.selection().contains(chest)).findFirst().orElse(null);
            float[] box = target == null ? null : screen.view().screenBox(target.id());
            if (box != null) {
                pointer((box[0] + box[2]) / 2, (box[1] + box[3]) / 2);
            }
            return 3;
        });
        then(0, () -> check(((NetworkScreen) mc().screen).view().hovered != null, "pointing at a place in the view finds it"));
        then(0, () -> shoot("input_7c_tooltip.png"));
        // The switch: stopped, then running again.
        clickAt(() -> new double[]{mc().screen.width - 196 - 8 - 92 + 40, 11}, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        then(4, () -> check(!hubConfig().enabled(), "the switch stops the icosahedron"));
        then(0, () -> shoot("input_7d_stopped.png"));
        clickAt(() -> new double[]{mc().screen.width - 196 - 8 - 92 + 40, 11}, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        then(4, () -> check(hubConfig().enabled(), "the switch starts it again"));
        then(1, () -> key(GLFW.GLFW_KEY_ESCAPE, true));
        then(40, () -> key(GLFW.GLFW_KEY_ESCAPE, false));
        then(0, () -> check(count(chest) == 384 && count(barrel) == 0,
                "set up only with mouse and keys, the network moved the cobblestone: chest " + count(chest) + ", barrel " + count(barrel)));
        then(2, () -> aim(center(hub).add(0, -1.5, 0)));
        then(0, () -> shoot("input_8_world.png"));
        // Not holding it: a place that is only air still shows its outline.
        then(1, () -> key(GLFW.GLFW_KEY_2, true));
        then(2, () -> key(GLFW.GLFW_KEY_2, false));
        then(2, () -> aim(center(hub).add(0, 2.5, 0)));
        then(3, () -> shoot("input_8b_air_not_held.png"));
        then(1, () -> key(GLFW.GLFW_KEY_1, true));
        then(2, () -> key(GLFW.GLFW_KEY_1, false));

        // Where it would go, and the names over the places.
        then(4, () -> aim(new Vec3(base.getX() + 2.5, base.getY() - 0.2, base.getZ() + 1.5)));
        then(0, () -> shoot("input_9_preview.png"));
        // Shift and right-click on a bound place: its name.
        then(3, () -> aim(center(chest)));
        then(3, () -> key(GLFW.GLFW_KEY_LEFT_SHIFT, true));
        rightClick();
        then(4, () -> check(mc().screen instanceof dev.locallogistics.client.RenameScreen, "shift+right-click on a bound chest opens the name box"));
        then(2, () -> typeText("Storage B"));
        then(2, () -> shoot("input_10_rename.png"));
        then(1, () -> key(GLFW.GLFW_KEY_ENTER, true));
        then(6, () -> key(GLFW.GLFW_KEY_ENTER, false));
        then(3, () -> key(GLFW.GLFW_KEY_LEFT_SHIFT, false));
        then(0, () -> check(heldConfig().nodes().stream().anyMatch(n -> n.selection().contains(chest) && n.name().equals("Storage B")),
                "the chest is named Storage B on the held icosahedron"));
        then(4, () -> aim(center(chest).add(0, 0.6, 0)));
        then(0, () -> shoot("input_11_named.png"));
        // The entry window: tag mode with several things, then conditions on data.
        then(3, () -> aim(center(hub)));
        rightClick();
        openPlace(barrel);
        clickAt(() -> {
            Rect2i area = ((FaceScreen) mc().screen).listArea(true);
            return new double[]{area.getX() + 9, area.getY() + 9};
        }, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        then(4, () -> check(mc().screen instanceof dev.locallogistics.client.EntryScreen, "right-click on an entry opens its window"));
        clickAt(() -> {
            int left = (mc().screen.width - dev.locallogistics.client.EntryScreen.WIDTH) / 2;
            int top = (mc().screen.height - dev.locallogistics.client.EntryScreen.HEIGHT) / 2;
            return new double[]{left + 8 + 2 * 82 + 40, top + 36};
        }, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        drag("cobbled deepslate", Items.COBBLED_DEEPSLATE, () -> mc().screen instanceof dev.locallogistics.client.EntryScreen entry ? entry.examplesArea() : null,
                "input_12_tag_drag.png");
        then(4, () -> shoot("input_13_tags.png"));
        clickAt(() -> {
            int left = (mc().screen.width - dev.locallogistics.client.EntryScreen.WIDTH) / 2;
            int top = (mc().screen.height - dev.locallogistics.client.EntryScreen.HEIGHT) / 2;
            return new double[]{left + 8 + 82 + 40, top + 36};
        }, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        then(2, () -> shoot("input_14_nbt.png"));
        clickAt(() -> {
            int left = (mc().screen.width - dev.locallogistics.client.EntryScreen.WIDTH) / 2;
            int top = (mc().screen.height - dev.locallogistics.client.EntryScreen.HEIGHT) / 2;
            return new double[]{left + 260 - 98 + 45, top + 48 + 48 + 7};
        }, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        then(3, () -> check(mc().screen instanceof dev.locallogistics.client.ConditionScreen, "edit conditions opens the condition window"));
        for (int i = 0; i < 2; i++) {
            clickAt(() -> {
                int left = (mc().screen.width - 316) / 2;
                int top = (mc().screen.height - (34 + 8 * 20 + 28)) / 2;
                return new double[]{left + 8 + 45, top + 34 + 8 * 20 + 28 - 14};
            }, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }
        then(3, () -> shoot("input_15_conditions.png"));
        then(1, () -> key(GLFW.GLFW_KEY_ESCAPE, true));
        then(5, () -> key(GLFW.GLFW_KEY_ESCAPE, false));
        then(2, () -> shoot("input_16_entry_nbt.png"));
        then(1, () -> key(GLFW.GLFW_KEY_ESCAPE, true));
        then(5, () -> key(GLFW.GLFW_KEY_ESCAPE, false));
        then(3, () -> shoot("input_17_face_after.png"));
        // A fluid by name, then a fluid tag: drawn as the fluid itself, not a bucket.
        for (String name : new String[]{"minecraft:lava", "#minecraft:water"}) {
            clickAt(() -> {
                net.minecraft.client.gui.components.EditBox box = mc().screen.children().stream()
                        .filter(c -> c instanceof net.minecraft.client.gui.components.EditBox e && e.getWidth() == 200)
                        .map(c -> (net.minecraft.client.gui.components.EditBox) c).findFirst().orElseThrow();
                return new double[]{box.getX() + 20, box.getY() + 7};
            }, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            then(2, () -> typeText(name));
            then(1, () -> key(GLFW.GLFW_KEY_ENTER, true));
            then(3, () -> key(GLFW.GLFW_KEY_ENTER, false));
        }
        then(3, () -> shoot("input_18_fluids.png"));
    }

    @SubscribeEvent
    static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = mc();
        File flag = new File(minecraft.gameDirectory, "smoke.flag");
        if (!flag.exists() || !wanted(flag)) {
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        switch (stage) {
            case 0 -> {
                if (!(minecraft.screen instanceof TitleScreen)) {
                    return;
                }
                minecraft.getWindow().setWindowed(1600, 900);
                minecraft.options.pauseOnLostFocus = false;
                LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                        WorldDataConfiguration.DEFAULT);
                minecraft.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                stage = 1;
            }
            case 1 -> {
                if (minecraft.player == null || minecraft.getSingleplayerServer() == null || minecraft.screen != null) {
                    return;
                }
                wait = 60;
                stage = 2;
            }
            case 2 -> {
                MinecraftServer server = minecraft.getSingleplayerServer();
                server.submit(() -> build(server)).join();
                plan();
                wait = 40;
                stage = 3;
            }
            case 3 -> {
                if (minecraft.screen == null && !minecraft.mouseHandler.isMouseGrabbed()) {
                    minecraft.mouseHandler.grabMouse();
                }
                IntSupplier next = STEPS.poll();
                if (next == null) {
                    stage = 4;
                    return;
                }
                try {
                    wait = next.getAsInt();
                } catch (RuntimeException e) {
                    check(false, "step threw " + e);
                    wait = 2;
                }
            }
            default -> {
                long failed = REPORT.stream().filter(line -> line.startsWith("FAIL")).count();
                log("DONE " + (REPORT.size() - failed) + " passed, " + failed + " failed");
                try {
                    Files.write(new File(minecraft.gameDirectory, "input_report.txt").toPath(), REPORT);
                } catch (IOException ignored) {
                }
                flag.delete();
                minecraft.stop();
            }
        }
    }

    private static Void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        base = player.blockPosition();
        barrel = base.offset(0, 0, 4);
        chest = base.offset(-3, 0, 4);
        stone = base.offset(4, 0, 4);
        hub = base.offset(0, 0, 2);
        level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(barrel) instanceof BaseContainerBlockEntity box) {
            for (int i = 0; i < 6; i++) {
                box.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            }
        }
        for (int x = 3; x <= 5; x++) {
            level.setBlockAndUpdate(base.offset(x, 0, 4), Blocks.STONE.defaultBlockState());
        }
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LocalLogistics.ICOSAHEDRON_ITEM.get()));
        player.teleportTo(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 20);
        return null;
    }
}
