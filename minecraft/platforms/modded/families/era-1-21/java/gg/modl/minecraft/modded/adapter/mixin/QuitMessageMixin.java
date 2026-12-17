package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class QuitMessageMixin {
    @Shadow
    public ServerPlayer player;

    @WrapWithCondition(method = "removePlayerFromWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private boolean modl$announceQuit(PlayerList players, Component message, boolean overlay) {
        return !FeatureHooks.silencesQuit(player);
    }
}
