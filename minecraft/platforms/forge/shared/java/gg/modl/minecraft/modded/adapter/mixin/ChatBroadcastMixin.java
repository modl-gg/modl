package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.forge.ForgeChat;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ChatBroadcastMixin {
    @Inject(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;)V", at = @At("HEAD"), cancellable = true)
    private void modl$decideChat(PlayerChatMessage message, CallbackInfo callback) {
        if (!ForgeChat.allows(((ServerGamePacketListenerImpl) (Object) this).player, message.signedContent())) callback.cancel();
    }

    @Inject(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;)V", at = @At("TAIL"))
    private void modl$chatDelivered(PlayerChatMessage message, CallbackInfo callback) {
        ForgeChat.delivered(((ServerGamePacketListenerImpl) (Object) this).player, message.signedContent());
    }
}
