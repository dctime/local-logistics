package dev.locallogistics.client;

import dev.locallogistics.LocalLogistics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = LocalLogistics.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    static void onSetup(FMLClientSetupEvent event) {
        LocalLogistics.openNetwork = NetworkScreen::open;
        LocalLogistics.openTome = TomeScreen::open;
    }

    @SubscribeEvent
    static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(LocalLogistics.ICOSAHEDRON_ENTITY.get(), context -> new IcosahedronRenderer());
    }

    @SubscribeEvent
    static void onGuiLayers(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "binding", (gui, graphics, partialTick, width, height) -> BindingController.drawHud(graphics, partialTick));
    }
}
