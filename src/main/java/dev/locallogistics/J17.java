package dev.locallogistics;

import java.util.List;

/** What Java 21 has and Java 17, which Minecraft 1.20.1 runs on, does not. */
public final class J17 {
    private J17() {}

    public static <T> T last(List<T> list) {
        return list.get(list.size() - 1);
    }

    public static int clamp(long value, int min, int max) {
        return (int) Math.min(max, Math.max(min, value));
    }

    public static long clamp(long value, long min, long max) {
        return Math.min(max, Math.max(min, value));
    }

    public static double clamp(double value, double min, double max) {
        return Math.min(max, Math.max(min, value));
    }

    public static float clamp(float value, float min, float max) {
        return Math.min(max, Math.max(min, value));
    }

    public static net.minecraft.world.phys.AABB encapsulating(net.minecraft.core.BlockPos a, net.minecraft.core.BlockPos b) {
        return new net.minecraft.world.phys.AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    public static net.minecraft.core.BlockPos min(net.minecraft.core.BlockPos a, net.minecraft.core.BlockPos b) {
        return new net.minecraft.core.BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }

    public static net.minecraft.core.BlockPos max(net.minecraft.core.BlockPos a, net.minecraft.core.BlockPos b) {
        return new net.minecraft.core.BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }
}
