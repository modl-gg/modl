package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.fabric.command.CommandSourceFacts.Executor;
import gg.modl.minecraft.fabric.command.CommandSourceFacts.Source;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandOriginClassifierTest {
    private final UUID player = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @Test
    void eachSourceWithoutAnExecutorIsItsIssuer() {
        assertEquals(CommandOrigin.serverConsole(), classify(Source.SERVER, null, ConsoleDispatch.CONSOLE_INPUT, Executor.NONE, null));
        assertEquals(CommandOrigin.remoteConsole(), classify(Source.REMOTE_CONSOLE, null, ConsoleDispatch.OTHER, Executor.NONE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, ConsoleDispatch.OTHER, Executor.NONE, null));
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, ConsoleDispatch.OTHER, Executor.NONE, null));
        assertEquals(CommandOrigin.unrecognized(), classify(Source.UNKNOWN, null, ConsoleDispatch.OTHER, Executor.NONE, null));
    }

    @Test
    void theServerSourceRunningADataPackFunctionIsAFunctionNotTheConsole() {
        CommandOrigin origin = classify(Source.SERVER, null, ConsoleDispatch.FUNCTION, Executor.NONE, null);

        assertEquals(CommandOrigin.function(), origin);
        assertEquals(false, origin.isLocalConsole());
    }

    @Test
    void theServerSourceOutsideTheConsoleInputIsAnotherModsConsoleCommand() {
        CommandOrigin origin = classify(Source.SERVER, null, ConsoleDispatch.OTHER, Executor.NONE, null);

        assertEquals(CommandOrigin.indirectConsole(), origin);
        assertEquals(false, origin.isLocalConsole());
    }

    @Test
    void theServerDispatchMattersOnlyForTheServerSource() {
        for (ConsoleDispatch dispatch : ConsoleDispatch.values()) {
            assertEquals(CommandOrigin.remoteConsole(), classify(Source.REMOTE_CONSOLE, null, dispatch, Executor.NONE, null));
            assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, dispatch, Executor.NONE, null));
            assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, dispatch, Executor.NONE, null));
        }
    }

    @Test
    void aSourceRunningAsItselfIsItsIssuer() {
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, ConsoleDispatch.OTHER, Executor.SOURCE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, ConsoleDispatch.OTHER, Executor.SOURCE, null));
    }

    @Test
    void executeAsAPlayerRunsAsThatPlayerForItsIssuer() {
        assertEquals(CommandOrigin.executedAs(CommandOrigin.serverConsole(), target),
                classify(Source.SERVER, null, ConsoleDispatch.CONSOLE_INPUT, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.function(), target),
                classify(Source.SERVER, null, ConsoleDispatch.FUNCTION, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), target),
                classify(Source.COMMAND_BLOCK, null, ConsoleDispatch.OTHER, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), target),
                classify(Source.REMOTE_CONSOLE, null, ConsoleDispatch.OTHER, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.player(player), target),
                classify(Source.PLAYER, player, ConsoleDispatch.OTHER, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.unrecognized(), target),
                classify(Source.UNKNOWN, null, ConsoleDispatch.OTHER, Executor.PLAYER, target));
    }

    @Test
    void executeAsYourselfIsYou() {
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, ConsoleDispatch.OTHER, Executor.PLAYER, player));
    }

    @Test
    void executeAsAnEntityThatIsNoPlayerActsAsNoPlayer() {
        CommandOrigin origin = classify(Source.COMMAND_BLOCK, null, ConsoleDispatch.OTHER, Executor.ENTITY, null);

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), origin);
        assertEquals(null, origin.actingPlayer());
    }

    @Test
    void factsNameAPlayerExactlyWhenTheyAreAboutOne() {
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.PLAYER, null, ConsoleDispatch.OTHER, Executor.NONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER, player, ConsoleDispatch.OTHER, Executor.NONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER, null, ConsoleDispatch.OTHER, Executor.PLAYER, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER, null, ConsoleDispatch.OTHER, Executor.ENTITY, target));
    }

    private static CommandOrigin classify(Source source, UUID sourcePlayer, ConsoleDispatch serverDispatch, Executor executor,
                                          UUID executorPlayer) {
        return CommandOriginClassifier.classify(new CommandSourceFacts(source, sourcePlayer, serverDispatch, executor, executorPlayer));
    }
}
