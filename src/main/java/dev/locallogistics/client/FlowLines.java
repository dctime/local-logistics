package dev.locallogistics.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.locallogistics.Config;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Resource;
import dev.locallogistics.transfer.Flow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The lines between an icosahedron and the places it is bound to: one sky-blue line each, and short white
 * stretches running along it the way things go, faster and closer together the more flows.
 */
public final class FlowLines {
    public static final int SKY = 0xFF6FD6FF;
    private static final int PULSE = 0xFFFFFFFF;
    private static final int OUT_OF_RANGE = 0xFFFF4A4A;

    private FlowLines() {}

    public record Line(Node node, Vec3 end, double out, double in, int outColor, int inColor, boolean inRange) {}

    public static List<Line> of(NetworkConfig config, List<Flow> flows, BlockPos hub) {
        Map<Integer, double[]> rates = new HashMap<>();
        Map<Integer, Resource[]> colors = new HashMap<>();
        for (Flow flow : flows) {
            if (!flow.active()) {
                continue;
            }
            add(rates, colors, flow.from(), 0, flow);
            add(rates, colors, flow.to(), 1, flow);
        }
        List<Line> lines = new ArrayList<>();
        for (Node node : config.nodes()) {
            double[] rate = rates.getOrDefault(node.id(), new double[4]);
            Resource[] color = colors.getOrDefault(node.id(), new Resource[2]);
            lines.add(new Line(node, node.selection().center(), rate[0], rate[1],
                    color[0] == null ? SKY : color[0].color, color[1] == null ? SKY : color[1].color,
                    node.selection().inRange(hub, Config.range())));
        }
        return lines;
    }

    /** Rates are in item units, so that a bucket a second counts as one item a second. */
    private static void add(Map<Integer, double[]> rates, Map<Integer, Resource[]> colors, int node, int direction, Flow flow) {
        double[] rate = rates.computeIfAbsent(node, id -> new double[4]);
        rate[direction] += flow.weight();
        if (flow.weight() > rate[2 + direction]) {
            rate[2 + direction] = flow.weight();
            colors.computeIfAbsent(node, id -> new Resource[2])[direction] = flow.resource();
        }
    }

    /** Everything is moved by offset, such as minus the block position for a block entity renderer. */
    public static void draw(VertexConsumer out, Matrix4f matrix, Draw.View view, Vec3 hubCenter, List<Line> lines, Vec3 offset,
                            double time, float alpha, double scale) {
        Vec3 hub = hubCenter.add(offset);
        for (Line line : lines) {
            Vec3 end = line.end().add(offset);
            if (!line.inRange()) {
                Draw.beam(out, matrix, view, hub, end, 0.02 * scale, OUT_OF_RANGE, alpha * 0.5F);
                continue;
            }
            line(out, matrix, view, hub, end, line.out(), line.in(), time, scale, alpha);
        }
    }

    /** One line: out is what comes from the place to the icosahedron, in what goes the other way, per second. */
    public static void line(VertexConsumer out, Matrix4f matrix, Draw.View view, Vec3 hub, Vec3 end, double fromPlace, double toPlace,
                            double time, double scale, float alpha) {
        boolean busy = fromPlace > 0 || toPlace > 0;
        Draw.beam(out, matrix, view, hub, end, 0.03 * scale, SKY, alpha * (busy ? 0.9F : 0.45F));
        if (fromPlace > 0) {
            pulses(out, matrix, view, end, hub, fromPlace, time, scale, alpha);
        }
        if (toPlace > 0) {
            pulses(out, matrix, view, hub, end, toPlace, time + 0.37, scale, alpha);
        }
    }

    /** White stretches from a to b, a little wider than the line so they read on top of it. */
    private static void pulses(VertexConsumer out, Matrix4f matrix, Draw.View view, Vec3 a, Vec3 b, double rate, double time,
                               double scale, float alpha) {
        double length = a.distanceTo(b);
        if (length < 0.05) {
            return;
        }
        double gap = Math.max(0.8, 2.2 - 0.45 * Math.log10(1 + rate)) * scale;
        double piece = Math.min(0.45 * scale, gap * 0.5);
        double offset = (time * speed(rate) * 2.4 * scale) % gap;
        for (double s = offset - gap; s < length; s += gap) {
            double from = Math.max(0, s);
            double to = Math.min(length, s + piece);
            if (to <= from) {
                continue;
            }
            Draw.beam(out, matrix, view, a.lerp(b, from / length), a.lerp(b, to / length), 0.05 * scale, PULSE, alpha);
        }
    }

    private static double speed(double rate) {
        return 0.8 + 0.6 * Math.log10(1 + rate);
    }
}
