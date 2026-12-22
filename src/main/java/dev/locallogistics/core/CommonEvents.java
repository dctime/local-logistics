package dev.locallogistics.core;

import dev.locallogistics.LocalLogistics;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = LocalLogistics.MOD_ID)
public final class CommonEvents {
    private CommonEvents() {}

    /** With the icosahedron in hand a left-click lets go of a bound place; it never starts breaking a block. */
    @SubscribeEvent
    static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity().getMainHandItem().is(LocalLogistics.ICOSAHEDRON_ITEM.get())) {
            event.setCanceled(true);
        }
    }
}
