package gg.modl.minecraft.fabric.compat;

import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.minecraft.modded.adapter.player.ProxyVerdictGuard;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public final class VerdictPayloads {
    private VerdictPayloads() {
    }

    public static void listen() {
        ResourceLocation channel = Objects.requireNonNull(Ids.parse(SignedConstants.SIGNED_PLUGIN_CHANNEL));
        ServerPlayNetworking.registerGlobalReceiver(channel, (server, player, handler, buffer, responses) -> {
            byte[] payload = new byte[buffer.readableBytes()];
            buffer.readBytes(payload);
            ProxyVerdictGuard.received(player, payload);
        });
    }
}
