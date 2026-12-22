package dev.locallogistics.client;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.logic.Face;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A short show in the tome: a tiny world and a hand that works in it. Everything is a function of the time, so that
 * the show can be paused, wound back or started over at any moment.
 */
final class TomeScene {
    /** A line between the icosahedron and a bound place, as wide as what flows each way. */
    record Beam(Vec3 hub, Vec3 node, double out, double in, int color) {}

    /** An item on its way along a path; it disappears at the end. */
    record Mover(ItemStack stack, List<Vec3> path, double start, double duration) {
        @Nullable
        Vec3 at(double time) {
            double t = (time - start) / duration;
            if (t < 0 || t > 1) {
                return null;
            }
            double total = 0;
            for (int i = 1; i < path.size(); i++) {
                total += path.get(i - 1).distanceTo(path.get(i));
            }
            double walked = t * total;
            for (int i = 1; i < path.size(); i++) {
                double length = path.get(i - 1).distanceTo(path.get(i));
                if (walked <= length) {
                    return path.get(i - 1).lerp(path.get(i), length == 0 ? 0 : walked / length);
                }
                walked -= length;
            }
            return dev.locallogistics.J17.last(path);
        }
    }

    record Label(ItemStack stack, long count) {}

    record Bound(AABB box, int color) {}

    record Tint(BlockPos pos, Direction side, int color) {}

    /** 0 left, 1 right, 2 and 3 the wheel up and down; on a screen the click is where the pointer is. */
    record Click(double time, int button, boolean onScreen) {}

    /** A screen that a click opened, drawn by the real screen of the mod. focus is the part of it that fills the page. */
    sealed interface Gui permits NetworkGui, FaceGui, EntryGui {}

    record NetworkGui(NetworkHandle.Preview handle) implements Gui {}

    record FaceGui(NetworkHandle.Preview handle, int node, Face face, boolean addToSend, List<ItemStack> inventory, int[] focus) implements Gui {}

    record EntryGui(FaceGui face, boolean send, int index, String amount, @Nullable dev.locallogistics.logic.Matcher.Type mode) implements Gui {}

    static final class State {
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        @Nullable
        BlockPos hub;
        @Nullable
        BlockPos secondHub;
        final Map<String, Bound> bound = new LinkedHashMap<>();
        @Nullable
        AABB ghost;
        final Map<String, Beam> beams = new LinkedHashMap<>();
        final List<Mover> movers = new ArrayList<>();
        final Map<BlockPos, Label> labels = new HashMap<>();
        final Map<BlockPos, Component> names = new HashMap<>();
        final Map<Vec3, ItemStack> ground = new LinkedHashMap<>();
        final List<Tint> tints = new ArrayList<>();
        ItemStack main = new ItemStack(LocalLogistics.ICOSAHEDRON_ITEM.get());
        boolean sneaking;
        @Nullable
        Component hud;
        @Nullable
        Gui gui;
        double guiSince;
        Component caption = Component.empty();
    }

    private record Event(double time, Consumer<State> action) {}

    private record Key(double time, Vec3 pos) {}

    final String id;
    private final List<Event> events = new ArrayList<>();
    private final List<Key> hand = new ArrayList<>();
    private final List<Key> pointer = new ArrayList<>();
    final List<Click> clicks = new ArrayList<>();
    final List<Double> steps = new ArrayList<>();
    private double now;
    private Vec3 handPos;
    private Vec3 pointerPos = Vec3.ZERO;

    TomeScene(String id, Vec3 handStart) {
        this.id = id;
        this.handPos = handStart;
        hand.add(new Key(0, handStart));
        pointer.add(new Key(0, pointerPos));
    }

    double length() {
        return now;
    }

    State at(double time) {
        events.sort(Comparator.comparingDouble(Event::time));
        State state = new State();
        for (Event event : events) {
            if (event.time() <= time) {
                event.action().accept(state);
            }
        }
        return state;
    }

    Vec3 handAt(double time) {
        return follow(hand, time);
    }

    Vec3 pointerAt(double time) {
        return follow(pointer, time);
    }

    private static Vec3 follow(List<Key> keys, double time) {
        Key before = keys.get(0);
        for (Key key : keys) {
            if (key.time() > time) {
                double t = (time - before.time()) / Math.max(1.0E-6, key.time() - before.time());
                return before.pos().lerp(key.pos(), Mth.smoothstep(Mth.clamp(t, 0, 1)));
            }
            before = key;
        }
        return before.pos();
    }

    @Nullable
    Click clickAt(double time) {
        Click found = null;
        for (Click click : clicks) {
            if (click.time() <= time && time - click.time() < 0.45) {
                found = click;
            }
        }
        return found;
    }

    /** Lowest and highest corner of everything, for fitting the scene into the page. */
    Vec3[] bounds() {
        List<Vec3> points = new ArrayList<>();
        for (State state : List.of(at(0), at(Double.MAX_VALUE))) {
            state.blocks.keySet().forEach(pos -> {
                points.add(Vec3.atLowerCornerOf(pos));
                points.add(Vec3.atLowerCornerOf(pos).add(1, 1, 1));
            });
            if (state.hub != null) {
                points.add(Vec3.atCenterOf(state.hub));
            }
            state.bound.values().forEach(bound -> {
                points.add(new Vec3(bound.box().minX, bound.box().minY, bound.box().minZ));
                points.add(new Vec3(bound.box().maxX, bound.box().maxY, bound.box().maxZ));
            });
        }
        Vec3 min = new Vec3(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE);
        Vec3 max = min.scale(-1);
        for (Vec3 point : points) {
            min = new Vec3(Math.min(min.x, point.x), Math.min(min.y, point.y), Math.min(min.z, point.z));
            max = new Vec3(Math.max(max.x, point.x), Math.max(max.y, point.y), Math.max(max.z, point.z));
        }
        return new Vec3[]{min, max};
    }

    // Writing a scene ---------------------------------------------------------------------------------------------

    TomeScene does(Consumer<State> action) {
        events.add(new Event(now, action));
        return this;
    }

    /** Does something a while from now, without moving the time on. */
    TomeScene later(double delay, Consumer<State> action) {
        events.add(new Event(now + delay, action));
        return this;
    }

    TomeScene pause(double seconds) {
        now += seconds;
        return this;
    }

    TomeScene caption(String key) {
        Component text = Component.translatable("tome.local_logistics." + id + "." + key);
        steps.add(now);
        return does(state -> state.caption = text);
    }

    TomeScene move(Vec3 to, double seconds) {
        hand.add(new Key(now, handPos));
        now += seconds;
        hand.add(new Key(now, to));
        handPos = to;
        return this;
    }

    TomeScene click(int button) {
        clicks.add(new Click(now, button, false));
        now += 0.2;
        return this;
    }

    TomeScene rightClick(Vec3 at, Consumer<State> action) {
        return move(at, 0.8).pause(0.15).click(1).does(action).pause(0.35);
    }

    TomeScene leftClick(Vec3 at, Consumer<State> action) {
        return move(at, 0.8).pause(0.15).click(0).does(action).pause(0.35);
    }

    /** A turn of the wheel with the hand where it is. */
    TomeScene scroll(boolean down, Consumer<State> action) {
        clicks.add(new Click(now, down ? 3 : 2, false));
        now += 0.25;
        return does(action).pause(0.45);
    }

    TomeScene point(double x, double y, double seconds) {
        Vec3 to = new Vec3(x, y, 0);
        pointer.add(new Key(now, pointerPos));
        now += seconds;
        pointer.add(new Key(now, to));
        pointerPos = to;
        return this;
    }

    /** Moves the pointer there, clicks, and then shows the screen as the click leaves it. */
    TomeScene press(double x, double y, boolean right, Gui after) {
        point(x, y, 0.7).pause(0.12);
        clicks.add(new Click(now, right ? 1 : 0, true));
        now += 0.2;
        return gui(after).pause(0.3);
    }

    TomeScene gui(Gui gui) {
        double since = now;
        return does(state -> {
            if (state.gui == null) {
                state.guiSince = since;
            }
            state.gui = gui;
        });
    }

    TomeScene closeGui() {
        return does(state -> state.gui = null);
    }

    /** Counts a label from one number to another while things travel. */
    TomeScene count(BlockPos pos, ItemStack stack, long from, long to, double seconds) {
        return count(pos, stack, from, to, seconds, 0);
    }

    /** The same, starting a while from now. */
    TomeScene count(BlockPos pos, ItemStack stack, long from, long to, double seconds, double delay) {
        long steps = Math.abs(to - from);
        int shown = (int) Math.min(steps, 40);
        for (int i = 0; i <= shown; i++) {
            long value = from + (to - from) * i / Math.max(1, shown);
            events.add(new Event(now + delay + seconds * i / Math.max(1, shown), state -> state.labels.put(pos, new Label(stack, value))));
        }
        return this;
    }

    /** Items that set off a while from now. */
    TomeScene send(ItemStack stack, List<Vec3> path, int count, double spacing, double seconds, double delay) {
        for (int i = 0; i < count; i++) {
            Mover mover = new Mover(stack, path, now + delay + i * spacing, seconds);
            events.add(new Event(now, state -> state.movers.add(mover)));
        }
        return this;
    }

    /** Items that go along a path one after the other, without moving the time on. */
    TomeScene send(ItemStack stack, List<Vec3> path, int count, double spacing, double seconds) {
        for (int i = 0; i < count; i++) {
            Mover mover = new Mover(stack, path, now + i * spacing, seconds);
            events.add(new Event(now, state -> state.movers.add(mover)));
        }
        return this;
    }

    // Helpers ---------------------------------------------------------------------------------------------------

    static Vec3 center(BlockPos pos) {
        return Vec3.atCenterOf(pos);
    }

    static Vec3 top(BlockPos pos) {
        return Vec3.atCenterOf(pos).add(0, 0.5, 0);
    }

    static List<Vec3> path(Vec3... points) {
        return List.of(points);
    }
}
