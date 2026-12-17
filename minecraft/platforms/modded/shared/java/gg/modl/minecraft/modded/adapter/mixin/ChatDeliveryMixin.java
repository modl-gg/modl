package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.modded.adapter.player.PlayerHooks;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public abstract class ChatDeliveryMixin {
    @Inject(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V",
            at = @At("TAIL"))
    private void modl$chatDelivered(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound type, CallbackInfo callback) {
        PlayerHooks.chatDelivered(sender, message.signedContent());
    }
}
