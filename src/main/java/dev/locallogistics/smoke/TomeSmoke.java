package dev.locallogistics.smoke;

import dev.locallogistics.LocalLogistics;
import dev.locallogistics.client.TomeScreen;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;

/** Development only, never in the jar: with smoke.flag in the game folder, photographs every step of the tome and quits. */
@EventBusSubscriber(modid = LocalLogistics.MOD_ID, value = Dist.CLIENT)
public final class TomeSmoke {
    private static List<double[]> shots;
    private static int index;
    private static int wait;
    private static TomeScreen tome;
    private static double offset = 1.3;

    private TomeSmoke() {}

    @SubscribeEvent
    static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        File flag = new File(minecraft.gameDirectory, "smoke.flag");
        if (!flag.exists() || WorldSmoke.wanted(flag) || InputSmoke.wanted(flag) || dev.locallogistics.challenge.ChallengeSetup.wanted(flag)) {
            return;
        }
        if (shots == null) {
            if (!(minecraft.screen instanceof TitleScreen)) {
                return;
            }
            minecraft.getWindow().setWindowed(1600, 900);
            try {
                String[] settings = java.nio.file.Files.readString(flag.toPath()).trim().split("\\s+");
                if (settings.length > 0 && !settings[0].isEmpty()) {
                    offset = Double.parseDouble(settings[0]);
                }
                if (settings.length > 1) {
                    minecraft.getLanguageManager().setSelected(settings[1]);
                    minecraft.reloadResourcePacks();
                    wait = 100;
                }
            } catch (java.io.IOException | NumberFormatException ignored) {
                // defaults
            }
            tome = new TomeScreen();
            minecraft.setScreen(tome);
            shots = new ArrayList<>();
            for (int chapter = 0; chapter < tome.chapters(); chapter++) {
                for (double step : tome.steps(chapter)) {
                    shots.add(new double[]{chapter, Math.min(step + offset, tome.length(chapter) - 0.05)});
                }
            }
            wait = Math.max(wait, 20);
            return;
        }
        if (wait-- > 0) {
            return;
        }
        if (index > 0) {
            double[] last = shots.get(index - 1);
            Screenshot.grab(minecraft.gameDirectory, "tome_" + (int) last[0] + "_" + String.format("%02d", index - 1) + ".png",
                    minecraft.getMainRenderTarget(), message -> {});
        }
        if (index >= shots.size()) {
            flag.delete();
            minecraft.stop();
            return;
        }
        double[] shot = shots.get(index++);
        if (minecraft.screen != tome) {
            minecraft.setScreen(tome);
        }
        tome.show((int) shot[0], shot[1]);
        wait = 4;
    }
}
