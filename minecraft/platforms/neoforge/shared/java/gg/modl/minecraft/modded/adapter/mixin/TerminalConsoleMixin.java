package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gg.modl.minecraft.modded.adapter.command.ConsoleLines;
import net.neoforged.neoforge.server.console.TerminalHandler;
import org.jline.reader.LineReader;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TerminalHandler.class, remap = false)
public abstract class TerminalConsoleMixin {
    @WrapOperation(method = "handleCommands", at = @At(value = "INVOKE", target = "Lorg/jline/reader/LineReader;readLine(Ljava/lang/String;)Ljava/lang/String;"))
    private static @Nullable String modl$markTypedLine(LineReader reader, String prompt, Operation<String> original) {
        return ConsoleLines.vanillaConsole().terminalLine(original.call(reader, prompt));
    }
}
