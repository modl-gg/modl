package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import gg.modl.minecraft.modded.adapter.features.DeathMessages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayer.class)
public abstract class DeathMessageMixin {
    @ModifyExpressionValue(method = "die", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/CombatTracker;getDeathMessage()Lnet/minecraft/network/chat/Component;"))
    private Component modl$deathMessage(Component message, @Local(argsOnly = true) DamageSource source) {
        return DeathMessages.shownFor((ServerPlayer) (Object) this, source, message);
    }

    @WrapWithCondition(method = "die", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private boolean modl$announceDeath(PlayerList players, Component message, boolean overlay) {
        return DeathMessages.isShown(message);
    }

    @WrapWithCondition(method = "die", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemToTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemToAllExceptTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V")})
    private boolean modl$announceDeathToTeams(PlayerList players, Player victim, Component message) {
        return DeathMessages.isShown(message);
    }
}
