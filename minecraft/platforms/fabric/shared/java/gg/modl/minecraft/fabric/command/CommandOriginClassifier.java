package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.CommandOrigin;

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
            case SERVER -> facts.silent() ? CommandOrigin.function() : CommandOrigin.serverConsole();
            case REMOTE_CONSOLE -> CommandOrigin.remoteConsole();
            case COMMAND_BLOCK -> CommandOrigin.commandBlock();
            case PLAYER -> CommandOrigin.player(Objects.requireNonNull(facts.sourcePlayer(), "player source"));
            case UNKNOWN -> CommandOrigin.unrecognized();
        };
    }
}
