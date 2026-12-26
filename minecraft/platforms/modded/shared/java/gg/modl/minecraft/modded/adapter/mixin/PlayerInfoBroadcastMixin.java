package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public abstract class PlayerInfoBroadcastMixin {
    @Inject(method = "broadcastAll(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void modl$hideFromPlayerInfo(Packet<?> packet, CallbackInfo callback) {
        if (!FeatureHooks.namesHiddenPlayer(packet)) return;
        PlayerList players = (PlayerList) (Object) this;
        for (ServerPlayer viewer : players.getPlayers()) {
            @Nullable Packet<?> shown = FeatureHooks.playerInfoFor(viewer, packet, players);
            if (shown != null) viewer.connection.send(shown);
        }
        callback.cancel();
    }
}
