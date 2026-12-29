package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerList.class)
public abstract class JoinMessageMixin {
    @WrapWithCondition(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private boolean modl$announceJoin(PlayerList players, Component message, boolean overlay,
                                      @Local(argsOnly = true) ServerPlayer player) {
        return !FeatureHooks.silencesJoin(player);
    }
}
