package gg.modl.minecraft.fabric.command;

import gg.modl.minecraft.core.command.CommandOrigin;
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
        assertEquals(CommandOrigin.serverConsole(), classify(Source.SERVER, null, false, Executor.NONE, null));
        assertEquals(CommandOrigin.remoteConsole(), classify(Source.REMOTE_CONSOLE, null, false, Executor.NONE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, false, Executor.NONE, null));
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, false, Executor.NONE, null));
        assertEquals(CommandOrigin.unrecognized(), classify(Source.UNKNOWN, null, false, Executor.NONE, null));
    }

    @Test
    void theSilentServerSourceIsAFunctionNotTheConsole() {
        CommandOrigin origin = classify(Source.SERVER, null, true, Executor.NONE, null);

        assertEquals(CommandOrigin.function(), origin);
        assertEquals(false, origin.isLocalConsole());
    }

    @Test
    void silenceMattersOnlyForTheServerSource() {
        assertEquals(CommandOrigin.remoteConsole(), classify(Source.REMOTE_CONSOLE, null, true, Executor.NONE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, true, Executor.NONE, null));
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, true, Executor.NONE, null));
    }

    @Test
    void aSourceRunningAsItselfIsItsIssuer() {
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, false, Executor.SOURCE, null));
        assertEquals(CommandOrigin.commandBlock(), classify(Source.COMMAND_BLOCK, null, false, Executor.SOURCE, null));
    }

    @Test
    void executeAsAPlayerRunsAsThatPlayerForItsIssuer() {
        assertEquals(CommandOrigin.executedAs(CommandOrigin.serverConsole(), target),
                classify(Source.SERVER, null, false, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.function(), target),
                classify(Source.SERVER, null, true, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), target),
                classify(Source.COMMAND_BLOCK, null, false, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), target),
                classify(Source.REMOTE_CONSOLE, null, false, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.player(player), target),
                classify(Source.PLAYER, player, false, Executor.PLAYER, target));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.unrecognized(), target),
                classify(Source.UNKNOWN, null, false, Executor.PLAYER, target));
    }

    @Test
    void executeAsYourselfIsYou() {
        assertEquals(CommandOrigin.player(player), classify(Source.PLAYER, player, false, Executor.PLAYER, player));
    }

    @Test
    void executeAsAnEntityThatIsNoPlayerActsAsNoPlayer() {
        CommandOrigin origin = classify(Source.COMMAND_BLOCK, null, false, Executor.ENTITY, null);

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), origin);
        assertEquals(null, origin.actingPlayer());
    }

    @Test
    void factsNameAPlayerExactlyWhenTheyAreAboutOne() {
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.PLAYER, null, false, Executor.NONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER, player, false, Executor.NONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER, null, false, Executor.PLAYER, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandSourceFacts(Source.SERVER, null, false, Executor.ENTITY, target));
    }

    private static CommandOrigin classify(Source source, UUID sourcePlayer, boolean silent, Executor executor, UUID executorPlayer) {
        return CommandOriginClassifier.classify(new CommandSourceFacts(source, sourcePlayer, silent, executor, executorPlayer));
    }
}
