package dev.locallogistics.smoke;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.client.FaceScreen;
import dev.locallogistics.client.NetworkHandle;
import dev.locallogistics.client.NetworkScreen;
import dev.locallogistics.core.IcosahedronBlockEntity;
import dev.locallogistics.logic.Entry;
import dev.locallogistics.logic.Face;
import dev.locallogistics.logic.FaceRules;
import dev.locallogistics.logic.Matcher;
import dev.locallogistics.logic.NetworkConfig;
import dev.locallogistics.logic.Node;
import dev.locallogistics.logic.Selection;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;

/** Development only, never in the jar: with "world" in smoke.flag, builds a small network in a new flat world and photographs it. */
@EventBusSubscriber(modid = LocalLogistics.MOD_ID, value = Dist.CLIENT)
public final class WorldSmoke {
    static final String WORLD = "dl_smoke";
    private static int step;
    private static int wait;
    private static BlockPos hub;
    private static int firstNode;

    private WorldSmoke() {}

    static boolean wanted(File flag) {
        try {
            return Files.readString(flag.toPath()).trim().startsWith("world");
        } catch (IOException e) {
            return false;
        }
    }

    private static void shoot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.getMainRenderTarget(), message -> {});
    }

    @SubscribeEvent
    static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        File flag = new File(minecraft.gameDirectory, "smoke.flag");
        if (!flag.exists() || !wanted(flag)) {
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        switch (step) {
            case 0 -> {
                if (!(minecraft.screen instanceof TitleScreen)) {
                    return;
                }
                minecraft.getWindow().setWindowed(1600, 900);
                LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                        WorldDataConfiguration.DEFAULT);
                minecraft.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                step = 1;
            }
            case 1 -> {
                if (minecraft.player == null || minecraft.getSingleplayerServer() == null || minecraft.screen != null) {
                    return;
                }
                wait = 60;
                step = 2;
            }
            case 2 -> {
                MinecraftServer server = minecraft.getSingleplayerServer();
                server.execute(() -> build(server));
                wait = 100;
                step = 3;
            }
            case 3 -> {
                shoot(minecraft, "world_1_scene.png");
                wait = 5;
                step = 4;
            }
            case 4 -> {
                NetworkScreen.open(hub);
                wait = 10;
                step = 5;
            }
            case 5 -> {
                shoot(minecraft, "world_2_network.png");
                wait = 5;
                step = 6;
            }
            case 6 -> {
                minecraft.setScreen(new FaceScreen(NetworkHandle.live(hub), firstNode, minecraft.screen));
                wait = 10;
                step = 7;
            }
            case 7 -> {
                shoot(minecraft, "world_3_faces.png");
                wait = 5;
                step = 8;
            }
            case 8 -> {
                minecraft.setScreen(null);
                wait = 40;
                step = 9;
            }
            case 9 -> {
                // Everything moved by now: the chests show it, and the screen shows the rates.
                MinecraftServer server = minecraft.getSingleplayerServer();
                ServerLevel level = server.overworld();
                BaseContainerBlockEntity target = (BaseContainerBlockEntity) level.getBlockEntity(hub.offset(2, -2, 0));
                LocalLogistics.LOGGER_SMOKE.accept("target holds " + (target == null ? -1 : target.countItem(Items.COBBLESTONE)) + " cobblestone");
                shoot(minecraft, "world_4_after.png");
                wait = 5;
                step = 10;
            }
            default -> {
                flag.delete();
                minecraft.stop();
            }
        }
    }

    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        BlockPos base = player.blockPosition();
        BlockPos a = base.offset(2, 0, 4);
        BlockPos b = base.offset(6, 0, 4);
        hub = base.offset(4, 2, 4);
        level.setBlockAndUpdate(a, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(b, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(a) instanceof BaseContainerBlockEntity barrel) {
            for (int i = 0; i < 6; i++) {
                barrel.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            }
        }
        BlockPos q1 = base.offset(2, 0, 7);
        BlockPos q2 = base.offset(6, 0, 7);
        for (int x = 0; x <= 4; x++) {
            level.setBlockAndUpdate(q1.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(hub, LocalLogistics.ICOSAHEDRON.get().defaultBlockState());
        IcosahedronBlockEntity entity = (IcosahedronBlockEntity) level.getBlockEntity(hub);
        NetworkConfig config = NetworkConfig.EMPTY.add(Selection.single(a)).add(Selection.single(b)).add(Selection.area(q1, q2));
        List<Node> nodes = config.nodes();
        firstNode = nodes.get(0).id();
        Entry sendAll = Entry.of(Matcher.of(Matcher.Type.ANY_ITEM), true);
        Entry takeAll = Entry.of(Matcher.of(Matcher.Type.ANY_ITEM), false);
        config = config.edit(nodes.get(0).withRules(Face.UP, new FaceRules(List.of(sendAll), List.of())));
        config = config.edit(nodes.get(1).withRules(Face.UP, new FaceRules(List.of(), List.of(takeAll))));
        config = config.edit(nodes.get(2).withRules(Face.WORLD, new FaceRules(List.of(sendAll), List.of())));
        entity.setConfig(config);
        // Something to hold, so that the frames and the line above the hotbar show.
        ItemStack held = new ItemStack(LocalLogistics.ICOSAHEDRON_ITEM.get());
        LocalLogistics.NETWORK.set(held, config);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.teleportTo(level, base.getX() + 4.5, base.getY() + 1, base.getZ() - 1.5, 0, 28);
    }
}
