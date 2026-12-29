package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSourceStack;

import java.util.function.Predicate;

public final class CommandRequirements {
    private CommandRequirements() {
    }

    public static Predicate<CommandSourceStack> of(Predicate<CommandSourceStack> requirement) {
        return new SourceRequirement<>(requirement);
    }
}
