package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.modded.adapter.command.CommandSourceFacts.Executor;
import gg.modl.minecraft.modded.adapter.command.CommandSourceFacts.Source;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandOriginClassifierTest {
    private final UUID player = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @Test
    void eachSourceWithoutAnExecutorIsItsIssuer() {
        assertEquals(CommandOrigin.serverConsole(), classify(Source.SERVER_CONSOLE_INPUT, null, Executor.NONE, null));
        assertEquals(CommandOrigin.function(), classify(Source.SERVER_FUNCTION, null, Executor.NONE, null));
        assertEquals(CommandOrigin.indirectConsole(), classify(Source.SERVER_OTHER, null, Executor.NONE, null));
        assertEquals(CommandOrigin.remoteConsole(), classify(Source.REMOTE_CONSOLE, null, Executor.NONE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, Executor.NONE, null));
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, Executor.NONE, null));
        assertEquals(CommandOrigin.unrecognized(), classify(Source.UNKNOWN, null, Executor.NONE, null));
    }

    @Test
    void onlyTheTypedConsoleLineIsTheLocalConsole() {
        for (Source source : Source.values()) {
            UUID sourcePlayer = source == Source.PLAYER ? player : null;
            assertEquals(source == Source.SERVER_CONSOLE_INPUT, classify(source, sourcePlayer, Executor.NONE, null).isLocalConsole(),
                    source.name());
        }
    }

    @Test
    void aFunctionTheTypedLineStartsIsTheConsoleAndAnyOtherFunctionIsAFunction() {
        assertEquals(Source.SERVER_CONSOLE_INPUT, ServerDispatches.of(true, true));
        assertEquals(Source.SERVER_CONSOLE_INPUT, ServerDispatches.of(true, false));
        assertEquals(Source.SERVER_FUNCTION, ServerDispatches.of(false, true));
        assertEquals(Source.SERVER_OTHER, ServerDispatches.of(false, false));
    }

    @Test
    void aSourceRunningAsItselfIsItsIssuer() {
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, Executor.SOURCE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, Executor.SOURCE, null));
    }

    @Test
    void executeAsAPlayerRunsAsThatPlayerForItsIssuer() {
        assertEquals(CommandOrigin.executedAs(CommandOrigin.serverConsole(), target),
                classify(Source.SERVER_CONSOLE_INPUT, null, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.function(), target),
                classify(Source.SERVER_FUNCTION, null, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.indirectConsole(), target),
                classify(Source.SERVER_OTHER, null, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), target),
                classify(Source.COMMAND_BLOCK, null, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), target),
                classify(Source.REMOTE_CONSOLE, null, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.player(player), target),
                classify(Source.PLAYER, player, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.unrecognized(), target),
                classify(Source.UNKNOWN, null, Executor.PLAYER, target));
    }

    @Test
    void executeAsYourselfIsYou() {
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, Executor.PLAYER, player));
    }

    @Test
    void executeAsAnEntityThatIsNoPlayerActsAsNoPlayer() {
        CommandOrigin origin = classify(Source.COMMAND_BLOCK, null, Executor.ENTITY, null);

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), origin);
        assertEquals(null, origin.actingPlayer());
    }

    @Test
    void factsNameAPlayerExactlyWhenTheyAreAboutOne() {
        assertThrows(IllegalArgumentException.class, () -> new CommandSourceFacts(Source.PLAYER, null, Executor.NONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER_CONSOLE_INPUT, player, Executor.NONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER_OTHER, null, Executor.PLAYER, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER_FUNCTION, null, Executor.ENTITY, target));
    }

    private static CommandOrigin classify(Source source, @Nullable UUID sourcePlayer, Executor executor,
                                          @Nullable UUID executorPlayer) {
        return CommandOriginClassifier.classify(new CommandSourceFacts(source, sourcePlayer, executor, executorPlayer));
    }
}
