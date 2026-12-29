package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.ParseResults;
import gg.modl.minecraft.modded.adapter.player.PlayerHooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ChatCommandMixin {
    @Shadow
    public ServerPlayer player;

    @WrapOperation(method = "performChatCommand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/Commands;performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)I"))
    private int modl$checkCommand(Commands commands, ParseResults<CommandSourceStack> parsed, String command,
                                  Operation<Integer> original) {
        return PlayerHooks.allowsCommand(player, command) ? original.call(commands, parsed, command) : 0;
    }
}
