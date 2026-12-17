package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerList.class)
public abstract class ArrivalTabListMixin {
    @WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;)V"))
    private void modl$announceArrival(PlayerList players, Packet<?> packet, Operation<Void> broadcast) {
        for (ServerPlayer viewer : players.getPlayers()) {
            @Nullable Packet<?> shown = FeatureHooks.playerInfoFor(viewer, packet, players);
            if (shown != null) viewer.connection.send(shown);
        }
    }

    @WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void modl$listForArrival(ServerGamePacketListenerImpl connection, Packet<?> packet, Operation<Void> send) {
        @Nullable Packet<?> shown = FeatureHooks.playerInfoFor(connection.player, packet, (PlayerList) (Object) this);
        if (shown != null) send.call(connection, shown);
    }
}
