package gg.modl.minecraft.modded.adapter.command;

import com.mojang.brigadier.Command;
import gg.modl.minecraft.modded.adapter.compat.CommandRequirements;
import net.minecraft.commands.CommandSourceStack;

import java.util.function.Predicate;

public final class ServerSources {
    private static final int NOT_RUN = 0;

    private ServerSources() {
    }

    public static Predicate<CommandSourceStack> requirement(Predicate<CommandSourceStack> check) {
        return CommandRequirements.of(source -> source.getServer() == null || check.test(source));
    }

    public static Command<CommandSourceStack> command(Predicate<CommandSourceStack> check, Command<CommandSourceStack> command) {
        return context -> {
            CommandSourceStack source = context.getSource();
            return source.getServer() != null && check.test(source) ? command.run(context) : NOT_RUN;
        };
    }
}
