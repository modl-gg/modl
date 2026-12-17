package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.brigadier.tree.CommandNode;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.UUID;
import java.util.function.Predicate;

public final class TestRequirements {
    private TestRequirements() {
    }

    public static boolean admits(CommandNode<CommandSourceStack> node, CommandSourceStack source) {
        PermissionContext context = PermissionContext.create(UUID.randomUUID(), PermissionContext.Type.SYSTEM, PermissionLevel.OWNERS)
                .set(PermissionContext.COMMAND_SOURCE_STACK, source);
        return requirementOf(node).test(context);
    }

    @SuppressWarnings("unchecked")
    private static Predicate<Object> requirementOf(CommandNode<CommandSourceStack> node) {
        return (Predicate<Object>) (Predicate<?>) node.getRequirement();
    }
}
