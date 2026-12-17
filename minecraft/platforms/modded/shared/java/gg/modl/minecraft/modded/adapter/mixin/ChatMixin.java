package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import gg.modl.minecraft.modded.adapter.player.PlayerHooks;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ChatMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = {"method_44900", "m_244887_", "lambda$handleChat$0", "lambda$handleChat$6", "lambda$handleChat$7", "lambda$handleChat$10"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;filterTextPacket(Ljava/lang/String;)Ljava/util/concurrent/CompletableFuture;", remap = true),
            cancellable = true, require = 1, allow = 1, remap = false)
    private void modl$decideChat(CallbackInfo callback, @Local PlayerChatMessage message) {
        if (!PlayerHooks.allowsChat(player, message.signedContent())) callback.cancel();
    }

    @Inject(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;)V", at = @At("TAIL"))
    private void modl$chatDelivered(PlayerChatMessage message, CallbackInfo callback) {
        PlayerHooks.chatDelivered(player, message.signedContent());
    }
}
