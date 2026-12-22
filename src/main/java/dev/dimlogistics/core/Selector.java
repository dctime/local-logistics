package dev.dimlogistics.core;

import dev.dimlogistics.Config;
import dev.dimlogistics.DimensionalLogistics;
import dev.dimlogistics.logic.NetworkConfig;
import dev.dimlogistics.logic.SelectMode;
import dev.dimlogistics.logic.Selection;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** Binding places with an icosahedron in hand, on the server. */
public final class Selector {
    public static final int MIN_DISTANCE = 1;
    public static final int MAX_DISTANCE = 16;
    public static final int DEFAULT_DISTANCE = 3;

    private Selector() {}

    public static SelectMode mode(ItemStack stack) {
        return stack.getOrDefault(DimensionalLogistics.SELECT_MODE.get(), SelectMode.SINGLE);
    }

    public static int distance(ItemStack stack) {
        return stack.getOrDefault(DimensionalLogistics.SELECT_DISTANCE.get(), DEFAULT_DISTANCE);
    }

    public static NetworkConfig config(ItemStack stack) {
        return stack.getOrDefault(DimensionalLogistics.NETWORK.get(), NetworkConfig.EMPTY);
    }

    /** The block a remote pick points at: so far in front of the eyes, whatever is there. */
    public static BlockPos remotePoint(Player player, int distance) {
        Vec3 eye = player.getEyePosition();
        return BlockPos.containing(eye.add(player.getViewVector(1).scale(distance + 0.5)));
    }

    /** Shift and right-click; clicked is null when the click went into the air. */
    public static void click(ServerPlayer player, InteractionHand hand, @Nullable BlockPos clicked) {
        ItemStack stack = player.getItemInHand(hand);
        Level level = player.level();
        SelectMode mode = mode(stack);
        if (clicked != null && mode != SelectMode.REMOTE && level.getBlockState(clicked).is(DimensionalLogistics.ICOSAHEDRON.get())) {
            add(player, stack, Selection.link(clicked));
            return;
        }
        switch (mode) {
            case SINGLE -> {
                if (clicked == null) {
                    tell(player, Component.translatable("message.dimensional_logistics.need_block"));
                } else {
                    add(player, stack, Selection.single(clicked));
                }
            }
            case CONNECTED -> {
                if (clicked == null) {
                    tell(player, Component.translatable("message.dimensional_logistics.need_block"));
                } else {
                    List<BlockPos> blocks = connected(level, clicked, Config.connectedLimit());
                    add(player, stack, blocks.size() == 1 ? Selection.single(clicked) : Selection.connected(blocks));
                }
            }
            case REMOTE -> add(player, stack, Selection.remote(remotePoint(player, distance(stack))));
            case AREA -> {
                BlockPos target = clicked != null ? clicked : remotePoint(player, distance(stack));
                BlockPos corner = stack.get(DimensionalLogistics.CORNER.get());
                if (corner == null) {
                    stack.set(DimensionalLogistics.CORNER.get(), target);
                    tell(player, Component.translatable("message.dimensional_logistics.corner", target.getX(), target.getY(), target.getZ()));
                    player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.6F);
                    return;
                }
                stack.remove(DimensionalLogistics.CORNER.get());
                int span = Config.range() * 2 + 1;
                Selection area = Selection.area(corner, target);
                if (area.box().getXsize() > span || area.box().getYsize() > span || area.box().getZsize() > span) {
                    tell(player, Component.translatable("message.dimensional_logistics.too_big", span));
                    return;
                }
                add(player, stack, area);
            }
        }
    }

    private static void add(ServerPlayer player, ItemStack stack, Selection selection) {
        NetworkConfig config = config(stack);
        if (config.has(selection)) {
            tell(player, Component.translatable("message.dimensional_logistics.already"));
            return;
        }
        NetworkConfig added = config.add(selection);
        if (added == null) {
            tell(player, Component.translatable("message.dimensional_logistics.full", NetworkConfig.MAX_NODES));
            return;
        }
        stack.set(DimensionalLogistics.NETWORK.get(), added);
        tell(player, Component.translatable("message.dimensional_logistics.bound." + selection.kind().getSerializedName(),
                selection.size(), added.nodes().size()));
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 1.4F);
    }

    /** Left-click: lets go of a bound place, or of the first corner of an area. */
    public static void remove(ServerPlayer player, int id) {
        ItemStack stack = held(player);
        if (stack.isEmpty()) {
            return;
        }
        if (id < 0) {
            if (stack.remove(DimensionalLogistics.CORNER.get()) != null) {
                tell(player, Component.translatable("message.dimensional_logistics.corner_cleared"));
            }
            return;
        }
        NetworkConfig config = config(stack);
        if (config.node(id) != null) {
            stack.set(DimensionalLogistics.NETWORK.get(), config.remove(id));
            tell(player, Component.translatable("message.dimensional_logistics.unbound", config.nodes().size() - 1));
            player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.7F, 0.8F);
        }
    }

    /** Shift and right-click on a place already bound: its name, so that two chests can be told apart. */
    public static void rename(ServerPlayer player, int id, String name) {
        ItemStack stack = held(player);
        if (stack.isEmpty()) {
            return;
        }
        NetworkConfig config = config(stack);
        dev.dimlogistics.logic.Node node = config.node(id);
        if (node == null) {
            return;
        }
        String clean = name.strip();
        if (clean.length() > dev.dimlogistics.logic.Node.MAX_NAME) {
            clean = clean.substring(0, dev.dimlogistics.logic.Node.MAX_NAME);
        }
        stack.set(DimensionalLogistics.NETWORK.get(), config.edit(node.withName(clean)));
        tell(player, clean.isEmpty() ? Component.translatable("message.dimensional_logistics.name_cleared")
                : Component.translatable("message.dimensional_logistics.renamed", clean));
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.1F);
    }

    public static void setMode(ServerPlayer player, SelectMode mode, int distance) {
        ItemStack stack = held(player);
        if (!stack.isEmpty()) {
            stack.set(DimensionalLogistics.SELECT_MODE.get(), mode);
            stack.set(DimensionalLogistics.SELECT_DISTANCE.get(), Math.clamp(distance, MIN_DISTANCE, MAX_DISTANCE));
            if (mode != SelectMode.AREA) {
                stack.remove(DimensionalLogistics.CORNER.get());
            }
        }
    }

    public static ItemStack held(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(DimensionalLogistics.ICOSAHEDRON_ITEM.get())) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** The clicked block and every block of the same kind that touches it through a side. */
    public static List<BlockPos> connected(Level level, BlockPos start, int limit) {
        Block block = level.getBlockState(start).getBlock();
        List<BlockPos> found = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start.immutable());
        seen.add(start.immutable());
        int reach = Config.range() * 2;
        while (!queue.isEmpty() && found.size() < limit) {
            BlockPos pos = queue.poll();
            found.add(pos);
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (next.distManhattan(start) <= reach * 3 && Math.abs(next.getX() - start.getX()) <= reach
                        && Math.abs(next.getY() - start.getY()) <= reach && Math.abs(next.getZ() - start.getZ()) <= reach
                        && level.isLoaded(next) && seen.add(next) && level.getBlockState(next).is(block)) {
                    queue.add(next);
                }
            }
        }
        return found;
    }

    private static void tell(Player player, Component message) {
        player.displayClientMessage(message, true);
    }
}
