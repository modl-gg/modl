package gg.modl.minecraft.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gg.modl.minecraft.fabric.command.ConsoleInputRuns;
import net.minecraft.server.dedicated.DedicatedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(DedicatedServer.class)
public abstract class ConsoleInputMixin implements ConsoleInputRuns {
    @Unique
    private int modl$consoleInputs;

    @WrapMethod(method = "handleConsoleInputs")
    private void modl$markConsoleInput(Operation<Void> original) {
        modl$consoleInputs++;
        try {
            original.call();
        } finally {
            modl$consoleInputs--;
        }
    }

    @Override
    public boolean modl$runningConsoleInput() {
        return modl$consoleInputs > 0;
    }
}
