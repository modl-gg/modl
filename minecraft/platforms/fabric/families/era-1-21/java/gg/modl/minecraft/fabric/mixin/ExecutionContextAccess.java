package gg.modl.minecraft.fabric.mixin;

import net.minecraft.commands.execution.ExecutionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ExecutionContext.class)
public interface ExecutionContextAccess {
    @Accessor("currentFrameDepth")
    int modl$currentFrameDepth();
}
