package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gg.modl.minecraft.modded.adapter.compat.FunctionRunState;
import net.minecraft.commands.CommandFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerFunctionManager.class)
public abstract class FunctionRunMixin implements FunctionRunState {
    @Unique
    private int modl$functionRuns;

    @WrapMethod(method = "execute(Lnet/minecraft/commands/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/server/ServerFunctionManager$TraceCallbacks;)I")
    private int modl$markFunctionRun(CommandFunction function, CommandSourceStack source, ServerFunctionManager.TraceCallbacks tracer,
                                     Operation<Integer> original) {
        modl$functionRuns++;
        try {
            return original.call(function, source, tracer);
        } finally {
            modl$functionRuns--;
        }
    }

    @Override
    public boolean modl$runningFunction() {
        return modl$functionRuns > 0;
    }
}
