package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.ConsoleDispatch;

import java.util.Objects;

final class CommandOriginClassifier {
    private CommandOriginClassifier() {
    }

    static CommandOrigin classify(CommandSourceFacts facts) {
        CommandOrigin issuer = issuerOf(facts);
        return switch (facts.executor()) {
            case NONE, SOURCE -> issuer;
            case PLAYER -> CommandOrigin.executedAs(issuer, facts.executorPlayer());
            case ENTITY -> CommandOrigin.executedAs(issuer, null);
        };
    }

    private static CommandOrigin issuerOf(CommandSourceFacts facts) {
        return switch (facts.source()) {
            case SERVER_CONSOLE_INPUT -> ConsoleDispatch.CONSOLE_INPUT.origin();
            case SERVER_FUNCTION -> ConsoleDispatch.FUNCTION.origin();
            case SERVER_OTHER -> ConsoleDispatch.OTHER.origin();
            case REMOTE_CONSOLE -> CommandOrigin.remoteConsole();
            case COMMAND_BLOCK -> CommandOrigin.commandBlock();
            case PLAYER -> CommandOrigin.player(Objects.requireNonNull(facts.sourcePlayer(), "player source"));
            case UNKNOWN -> CommandOrigin.unrecognized();
        };
    }
}
