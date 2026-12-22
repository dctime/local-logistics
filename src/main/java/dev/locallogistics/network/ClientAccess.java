package dev.locallogistics.network;

import javax.annotation.Nullable;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** The client's level, reached without loading client classes on a dedicated server. */
final class ClientAccess {
    private ClientAccess() {}

    @Nullable
    static Level level() {
        return FMLEnvironment.dist.isClient() ? Holder.level() : null;
    }

    private static final class Holder {
        static Level level() {
            return net.minecraft.client.Minecraft.getInstance().level;
        }
    }
}
