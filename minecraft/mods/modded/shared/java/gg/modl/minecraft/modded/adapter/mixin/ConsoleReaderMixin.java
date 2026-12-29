package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gg.modl.minecraft.modded.adapter.command.ConsoleLines;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.BufferedReader;

@Mixin(targets = "net.minecraft.server.dedicated.DedicatedServer$1")
public abstract class ConsoleReaderMixin {
    @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Ljava/io/BufferedReader;readLine()Ljava/lang/String;"))
    private @Nullable String modl$markTypedLine(BufferedReader reader, Operation<String> original) {
        @Nullable String line = original.call(reader);
        if (line != null) ConsoleLines.vanillaConsole().typed(line);
        return line;
    }
}
