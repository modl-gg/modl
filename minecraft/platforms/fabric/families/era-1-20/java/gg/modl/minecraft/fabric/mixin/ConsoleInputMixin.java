package gg.modl.minecraft.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gg.modl.minecraft.fabric.command.ConsoleLines;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.dedicated.DedicatedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DedicatedServer.class)
public abstract class ConsoleInputMixin {
    @WrapOperation(method = "handleConsoleInputs", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/Commands;performPrefixedCommand(Lnet/minecraft/commands/CommandSourceStack;Ljava/lang/String;)I"))
    private int modl$performConsoleLine(Commands commands, CommandSourceStack source, String line, Operation<Integer> original) {
        return ConsoleLines.vanillaConsole().perform(line, () -> original.call(commands, source, line));
    }
}
