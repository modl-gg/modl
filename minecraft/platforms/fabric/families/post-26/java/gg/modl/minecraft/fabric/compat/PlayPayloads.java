package gg.modl.minecraft.fabric.compat;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;

final class PlayPayloads {
    private PlayPayloads() {
    }

    static PayloadTypeRegistry<RegistryFriendlyByteBuf> serverbound() {
        return PayloadTypeRegistry.serverboundPlay();
    }
}
