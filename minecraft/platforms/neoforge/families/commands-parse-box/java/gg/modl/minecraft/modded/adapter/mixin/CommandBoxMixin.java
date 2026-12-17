package gg.modl.minecraft.modded.adapter.mixin;

import com.mojang.brigadier.tree.CommandNode;
import gg.modl.minecraft.modded.adapter.compat.SourceRequirement;
import net.minecraft.commands.CommandBox;
import net.minecraft.server.permissions.PermissionSetSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(CommandBox.class)
public abstract class CommandBoxMixin {
    @Inject(method = "canNodeRun", at = @At("HEAD"), cancellable = true)
    private static void modl$testSourceRequirement(CommandNode<? extends PermissionSetSupplier> node, PermissionSetSupplier subject,
                                                   CallbackInfoReturnable<Boolean> result) {
        if (node.getRequirement() instanceof SourceRequirement<?> requirement) result.setReturnValue(requirement.cast().test(subject));
    }

    @Inject(method = "convertNodePermissionCheck", at = @At("HEAD"), cancellable = true)
    private static <T extends PermissionSetSupplier> void modl$keepSourceRequirement(Predicate<? extends PermissionSetSupplier> check,
                                                                                    CallbackInfoReturnable<Predicate<T>> result) {
        if (check instanceof SourceRequirement<?> requirement) result.setReturnValue(requirement.cast());
    }
}
