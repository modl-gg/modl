package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.brigadier.ParseResults;
import gg.modl.minecraft.modded.adapter.player.PlayerHooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ChatCommandMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "performUnsignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void modl$checkUnsignedCommand(String command, CallbackInfo callback) {
        if (!PlayerHooks.allowsCommand(player, command)) callback.cancel();
    }

    @WrapWithCondition(method = "performSignedChatCommand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/Commands;performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)V"))
    private boolean modl$checkSignedCommand(Commands commands, ParseResults<CommandSourceStack> parsed, String command) {
        return PlayerHooks.allowsCommand(player, command);
    }
}
