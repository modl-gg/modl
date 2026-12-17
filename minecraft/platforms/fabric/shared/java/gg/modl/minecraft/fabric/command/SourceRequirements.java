package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.fabric.compat.CommandRequirements;
import net.minecraft.commands.CommandSourceStack;

import java.util.function.Predicate;

public final class SourceRequirements {
    private SourceRequirements() {
    }

    public static Predicate<CommandSourceStack> onServer(Predicate<CommandSourceStack> requirement) {
        return CommandRequirements.of(source -> source.getServer() != null && requirement.test(source));
    }
}
