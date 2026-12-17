package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

record CommandSourceFacts(Source source, @Nullable UUID sourcePlayer, ConsoleDispatch serverDispatch, Executor executor,
                          @Nullable UUID executorPlayer) {
    enum Source {
        SERVER,
        REMOTE_CONSOLE,
        COMMAND_BLOCK,
        PLAYER,
        UNKNOWN
    }

    enum Executor {
        NONE,
        SOURCE,
        PLAYER,
        ENTITY
    }

    CommandSourceFacts {
        if ((source == Source.PLAYER) != (sourcePlayer != null)) {
            throw new IllegalArgumentException("only a player source names a player");
        }
        if ((executor == Executor.PLAYER) != (executorPlayer != null)) {
            throw new IllegalArgumentException("only a player executor names a player");
        }
    }
}
