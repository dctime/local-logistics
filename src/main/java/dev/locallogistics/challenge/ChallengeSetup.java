package dev.locallogistics.challenge;

import dev.locallogistics.LocalLogistics;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;

/** Development only: with "challenges" in smoke.flag, makes the challenge world, photographs it and quits. */
@EventBusSubscriber(modid = LocalLogistics.MOD_ID, value = Dist.CLIENT)
public final class ChallengeSetup {
    private static int stage;
    private static int wait;

    private ChallengeSetup() {}

    public static boolean wanted(File flag) {
        try {
            return Files.readString(flag.toPath()).trim().startsWith("challenges");
        } catch (IOException e) {
            return false;
        }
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
        switch (stage) {
            case 0 -> {
                if (!(minecraft.screen instanceof TitleScreen)) {
                    return;
                }
                minecraft.getWindow().setWindowed(1600, 900);
                minecraft.options.pauseOnLostFocus = false;
                LevelSettings settings = new LevelSettings("維度物流 挑戰關卡", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                        new GameRules(), WorldDataConfiguration.DEFAULT);
                minecraft.createWorldOpenFlows().createFreshLevel(Challenges.FOLDER, settings, new WorldOptions(7, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                stage = 1;
            }
            case 1 -> {
                if (minecraft.player == null || minecraft.getSingleplayerServer() == null || minecraft.screen != null) {
                    return;
                }
                wait = 40;
                stage = 2;
            }
            case 2 -> {
                MinecraftServer server = minecraft.getSingleplayerServer();
                server.submit(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    Challenges.generate(server, player);
                    player.teleportTo(server.overworld(), -90, Challenges.Y + 30, -22, 0, 45);
                }).join();
                wait = 120;
                stage = 3;
            }
            case 3 -> {
                Screenshot.grab(minecraft.gameDirectory, "challenges_overview.png", minecraft.getMainRenderTarget(), message -> {});
                MinecraftServer server = minecraft.getSingleplayerServer();
                server.submit(() -> server.getPlayerList().getPlayers().get(0).teleportTo(server.overworld(), 0.5, Challenges.Y, -5.5, 0, 10)).join();
                wait = 80;
                stage = 4;
            }
            case 4 -> {
                Screenshot.grab(minecraft.gameDirectory, "challenges_start.png", minecraft.getMainRenderTarget(), message -> {});
                wait = 10;
                stage = 5;
            }
            default -> {
                flag.delete();
                minecraft.stop();
            }
        }
    }
}
