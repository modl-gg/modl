package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import gg.modl.minecraft.modded.adapter.compat.DepartureMethod;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import gg.modl.minecraft.modded.adapter.player.PlayerDepartures;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class DepartureMixin {
    @Shadow
    public ServerPlayer player;

    @WrapWithCondition(method = DepartureMethod.NAME, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private boolean modl$announceQuit(PlayerList players, Component message, boolean overlay) {
        return !FeatureHooks.silencesQuit(player);
    }

    @Inject(method = DepartureMethod.NAME, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;remove(Lnet/minecraft/server/level/ServerPlayer;)V"))
    private void modl$left(CallbackInfo callback) {
        PlayerDepartures.left(player);
    }
}
