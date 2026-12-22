package dev.dimlogistics.client;

import dev.dimlogistics.DimensionalLogistics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = DimensionalLogistics.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    static void onSetup(FMLClientSetupEvent event) {
        DimensionalLogistics.openNetwork = NetworkScreen::open;
        DimensionalLogistics.openTome = TomeScreen::open;
    }

    @SubscribeEvent
    static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DimensionalLogistics.ICOSAHEDRON_ENTITY.get(), context -> new IcosahedronRenderer());
    }

    @SubscribeEvent
    static void onGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, DimensionalLogistics.id("binding"), BindingController::drawHud);
    }
}
