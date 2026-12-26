package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(ListPlayersCommand.class)
public abstract class ListPlayersCommandMixin {
    @ModifyExpressionValue(method = "format", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private static List<ServerPlayer> modl$listVisiblePlayers(List<ServerPlayer> online,
                                                              @Local(argsOnly = true) CommandSourceStack source) {
        return FeatureHooks.listedFor(source, online);
    }
}
