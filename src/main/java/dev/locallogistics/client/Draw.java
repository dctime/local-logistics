package dev.locallogistics.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Shapes made of colored quads, used the same way in the world, on the network screen and in the tome.
 * Coordinates are in whatever space the matrix maps from.
 */
public final class Draw {
    private static final List<Vec3[]> ICOSAHEDRON = solid(icosahedron());
    private static final Vec3 LIGHT = new Vec3(0.45, 0.8, -0.35).normalize();

    private Draw() {}

    /** Where the viewer is, or for flat views the direction towards the viewer. */
    public record View(Vec3 eye, boolean flat) {
        Vec3 toEye(Vec3 point) {
            return flat ? eye : eye.subtract(point);
        }
    }

    private static List<Vec3> icosahedron() {
        double golden = (1 + Math.sqrt(5)) / 2;
        List<Vec3> corners = new ArrayList<>();
        for (int one : new int[]{-1, 1}) {
            for (double other : new double[]{-golden, golden}) {
                corners.add(new Vec3(0, one, other).normalize());
                corners.add(new Vec3(one, other, 0).normalize());
                corners.add(new Vec3(other, 0, one).normalize());
            }
        }
        return corners;
    }

    /** All triangles between corners that are as close together as corners of the solid get. */
    private static List<Vec3[]> solid(List<Vec3> corners) {
        double edge = corners.stream().skip(1).mapToDouble(corners.get(0)::distanceTo).min().orElseThrow() + 1.0E-3;
        List<Vec3[]> faces = new ArrayList<>();
        for (int i = 0; i < corners.size(); i++) {
            for (int j = i + 1; j < corners.size(); j++) {
                for (int k = j + 1; k < corners.size(); k++) {
                    Vec3 a = corners.get(i);
                    Vec3 b = corners.get(j);
                    Vec3 c = corners.get(k);
                    if (a.distanceTo(b) < edge && b.distanceTo(c) < edge && a.distanceTo(c) < edge) {
                        faces.add(new Vec3[]{a, b, c});
                    }
                }
            }
        }
        return faces;
    }

    /** The icosahedron, turned by angle around the vertical, glassy white with violet edges of light. */
    public static void icosahedron(VertexConsumer out, Matrix4f matrix, Vec3 center, double radius, double angle, float alpha) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (Vec3[] face : ICOSAHEDRON) {
            Vec3[] turned = new Vec3[3];
            for (int i = 0; i < 3; i++) {
                Vec3 p = face[i];
                turned[i] = new Vec3(p.x * cos - p.z * sin, p.y, p.x * sin + p.z * cos);
            }
            Vec3 normal = turned[1].subtract(turned[0]).cross(turned[2].subtract(turned[0])).normalize();
            if (normal.dot(turned[0]) < 0) {
                normal = normal.scale(-1);
            }
            float light = (float) (0.5 + 0.5 * normal.dot(LIGHT));
            int color = FastColor.ARGB32.lerp(light, 0xFF6A4BC8, 0xFFF4ECFF);
            for (int corner : new int[]{0, 1, 2, 2}) {
                vertex(out, matrix, center.add(turned[corner].scale(radius)), color, alpha * (0.55F + 0.35F * light));
            }
        }
    }

    /** A strip from a to b that always faces the viewer. */
    public static void beam(VertexConsumer out, Matrix4f matrix, View view, Vec3 a, Vec3 b, double width, int color, float alpha) {
        Vec3 along = b.subtract(a);
        Vec3 side = along.cross(view.toEye(a.add(b).scale(0.5)));
        if (side.lengthSqr() < 1.0E-12) {
            return;
        }
        side = side.normalize().scale(width / 2);
        vertex(out, matrix, a.add(side), color, alpha);
        vertex(out, matrix, a.subtract(side), color, alpha);
        vertex(out, matrix, b.subtract(side), color, alpha);
        vertex(out, matrix, b.add(side), color, alpha);
    }

    /** A line with a soft glow around it. */
    public static void glowBeam(VertexConsumer out, Matrix4f matrix, View view, Vec3 a, Vec3 b, double width, int color, float alpha) {
        beam(out, matrix, view, a, b, width * 2.6, color, alpha * 0.18F);
        beam(out, matrix, view, a, b, width, color, alpha * 0.75F);
        beam(out, matrix, view, a, b, width * 0.35, 0xFFFFFFFF, alpha * 0.6F);
    }

    /** Small diamonds that travel from a to b; phase in blocks. */
    public static void flowDots(VertexConsumer out, Matrix4f matrix, View view, Vec3 a, Vec3 b, double size, double phase, int color, float alpha) {
        double length = a.distanceTo(b);
        if (length < 1.0E-3) {
            return;
        }
        double spacing = 0.7;
        Vec3 direction = b.subtract(a).scale(1 / length);
        for (double at = phase % spacing; at < length; at += spacing) {
            Vec3 center = a.add(direction.scale(at));
            Vec3 toEye = view.toEye(center).normalize();
            Vec3 right = direction.cross(toEye);
            if (right.lengthSqr() < 1.0E-9) {
                continue;
            }
            right = right.normalize().scale(size);
            Vec3 forward = direction.scale(size * 1.6);
            vertex(out, matrix, center.add(forward), 0xFFFFFFFF, alpha);
            vertex(out, matrix, center.add(right), color, alpha);
            vertex(out, matrix, center.subtract(forward), color, alpha * 0.6F);
            vertex(out, matrix, center.subtract(right), color, alpha);
        }
    }

    /** The edges of a box. */
    public static void box(VertexConsumer out, Matrix4f matrix, View view, AABB box, double width, int color, float alpha) {
        for (int i = 0; i < 8; i++) {
            for (int axis = 1; axis < 8; axis *= 2) {
                if ((i & axis) == 0) {
                    beam(out, matrix, view, corner(box, i), corner(box, i | axis), width, color, alpha);
                }
            }
        }
    }

    /** A see-through fill over every side of a box. */
    public static void fill(VertexConsumer out, Matrix4f matrix, AABB box, int color, float alpha) {
        double[][] faces = {
                {box.minX, box.minY, box.minZ, box.maxX, box.minY, box.maxZ, 1},
                {box.minX, box.maxY, box.minZ, box.maxX, box.maxY, box.maxZ, 1},
                {box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.minZ, 2},
                {box.minX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ, 2},
                {box.minX, box.minY, box.minZ, box.minX, box.maxY, box.maxZ, 0},
                {box.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, 0}};
        for (double[] f : faces) {
            Vec3 a = new Vec3(f[0], f[1], f[2]);
            Vec3 c = new Vec3(f[3], f[4], f[5]);
            Vec3 b;
            Vec3 d;
            if (f[6] == 1) {
                b = new Vec3(c.x, a.y, a.z);
                d = new Vec3(a.x, a.y, c.z);
            } else if (f[6] == 2) {
                b = new Vec3(c.x, a.y, a.z);
                d = new Vec3(a.x, c.y, a.z);
            } else {
                b = new Vec3(a.x, c.y, a.z);
                d = new Vec3(a.x, a.y, c.z);
            }
            vertex(out, matrix, a, color, alpha);
            vertex(out, matrix, b, color, alpha);
            vertex(out, matrix, c, color, alpha);
            vertex(out, matrix, d, color, alpha);
        }
    }

    private static Vec3 corner(AABB box, int i) {
        return new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
    }

    public static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 pos, int color, float alpha) {
        int a = dev.locallogistics.J17.clamp((int) (alpha * 255), 0, 255);
        out.vertex(matrix, (float) pos.x, (float) pos.y, (float) pos.z)
                .color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, a)
                .endVertex();
    }

    /** How wide a line is for how much flows through it, in blocks. */
    public static double width(double perSecond) {
        return perSecond <= 0 ? 0.025 : Math.min(0.28, 0.045 + 0.055 * Math.log10(1 + perSecond));
    }
}
