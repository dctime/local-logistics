package dev.locallogistics.port;

import net.minecraft.resources.ResourceLocation;

/** A message with a name, as payloads are on 1.20.5 and later; sent over the mod's channel on 1.20.1. */
public interface CustomPacketPayload {
    Type<? extends CustomPacketPayload> type();

    record Type<T extends CustomPacketPayload>(ResourceLocation id) {}
}
