package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import gg.modl.minecraft.modded.adapter.compat.SourcedParseContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseContext;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ParseContext.class)
public interface ParseContextMixin {
    @ModifyReturnValue(method = "of(Lnet/minecraft/commands/CommandSourceStack;)Lnet/minecraft/commands/ParseContext;", at = @At("RETURN"))
    private static ParseContext modl$keepSource(ParseContext context, CommandSourceStack source) {
        return new SourcedParseContext(context, () -> source);
    }

    @ModifyReturnValue(method = "of(Lnet/minecraft/server/level/ServerPlayer;)Lnet/minecraft/commands/ParseContext;", at = @At("RETURN"))
    private static ParseContext modl$keepPlayer(ParseContext context, ServerPlayer player) {
        return new SourcedParseContext(context, player::createCommandSourceStack);
    }
}
