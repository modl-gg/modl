package gg.modl.minecraft.modded.adapter.compat;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

public final class CommandRequirements {
    private static final boolean ALLOWED_WITHOUT_PERMISSION_CONTEXT = false;

    private CommandRequirements() {
    }

    public static Predicate<CommandSourceStack> of(Predicate<CommandSourceStack> requirement) {
        return PermissionPredicates.custom(context -> {
            @Nullable CommandSourceStack source = sourceOf(context);
            return source != null && requirement.test(source);
        }, ALLOWED_WITHOUT_PERMISSION_CONTEXT);
    }

    private static @Nullable CommandSourceStack sourceOf(PermissionContext context) {
        if (context.keys().contains(PermissionContext.COMMAND_SOURCE_STACK)) return context.get(PermissionContext.COMMAND_SOURCE_STACK);
        if (context.keys().contains(PermissionContext.ENTITY) && context.get(PermissionContext.ENTITY) instanceof ServerPlayer player) {
            return player.createCommandSourceStack();
        }
        return null;
    }
}
