package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeNetworkConsole;
import org.junit.jupiter.api.Test;
import revxrsal.commands.command.CommandActor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CommandOriginTest {
    private final UUID issuer = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @Test
    void onlyTheConsolesAndCommandBlocksActAsTheConsole() {
        assertTrue(CommandOrigin.serverConsole().actsAsConsole());
        assertTrue(CommandOrigin.remoteConsole().actsAsConsole());
        assertTrue(CommandOrigin.networkConsole().actsAsConsole());
        assertTrue(CommandOrigin.indirectConsole().actsAsConsole());
        assertTrue(CommandOrigin.function().actsAsConsole());
        assertTrue(CommandOrigin.commandBlock().actsAsConsole());
        assertFalse(CommandOrigin.player(issuer).actsAsConsole());
        assertFalse(CommandOrigin.executedAs(CommandOrigin.serverConsole(), target).actsAsConsole());
        assertFalse(CommandOrigin.unrecognized().actsAsConsole());
    }

    @Test
    void onlyTheServerConsoleIsTheLocalConsole() {
        for (CommandOrigin origin : everyOrigin()) {
            assertEquals(origin.kind() == CommandOrigin.Kind.SERVER_CONSOLE, origin.isLocalConsole(), origin.toString());
        }
    }

    @Test
    void directOriginsArePlayersTheServerConsoleAndRcon() {
        assertTrue(CommandOrigin.player(issuer).isDirect());
        assertTrue(CommandOrigin.serverConsole().isDirect());
        assertTrue(CommandOrigin.remoteConsole().isDirect());
        assertFalse(CommandOrigin.networkConsole().isDirect());
        assertFalse(CommandOrigin.indirectConsole().isDirect());
        assertFalse(CommandOrigin.function().isDirect());
        assertFalse(CommandOrigin.commandBlock().isDirect());
        assertFalse(CommandOrigin.executedAs(CommandOrigin.player(issuer), target).isDirect());
        assertFalse(CommandOrigin.unrecognized().isDirect());
    }

    @Test
    void thisServersConsoleIsTheConsoleTypedAtRconAndAnotherPluginsConsoleCommand() {
        for (CommandOrigin origin : everyOrigin()) {
            boolean expected = origin.kind() == CommandOrigin.Kind.SERVER_CONSOLE || origin.kind() == CommandOrigin.Kind.REMOTE_CONSOLE
                    || origin.kind() == CommandOrigin.Kind.INDIRECT_CONSOLE;
            assertEquals(expected, origin.isThisServersConsole(), origin.toString());
        }
    }

    @Test
    void executeAsActsAsTheTargetForTheIssuer() {
        CommandOrigin origin = CommandOrigin.executedAs(CommandOrigin.commandBlock(), target);

        assertEquals(CommandOrigin.Kind.EXECUTE_AS, origin.kind());
        assertEquals(CommandOrigin.commandBlock(), origin.issuer());
        assertEquals(target, origin.actingPlayer());
        assertEquals(target, origin.actorId());
    }

    @Test
    void executeAsAnEntityActsAsNoPlayer() {
        CommandOrigin origin = CommandOrigin.executedAs(CommandOrigin.serverConsole(), null);

        assertNull(origin.actingPlayer());
        assertEquals(CommandOrigin.serverConsole(), origin.issuer());
    }

    @Test
    void executeAsTheIssuingPlayerIsThatPlayer() {
        CommandOrigin self = CommandOrigin.player(issuer);

        assertEquals(self, CommandOrigin.executedAs(self, issuer));
        assertEquals(self, CommandOrigin.executedAs(CommandOrigin.executedAs(self, target), issuer));
    }

    @Test
    void nestedExecuteAsKeepsTheFirstIssuer() {
        CommandOrigin nested = CommandOrigin.executedAs(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), null), target);

        assertEquals(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), target), nested);
    }

    @Test
    void everyOriginHasItsOwnActorIdAndNoneIsTheAllZeroId() {
        Set<UUID> ids = new HashSet<>();
        for (CommandOrigin origin : everyOrigin()) {
            ids.add(origin.actorId());
            assertNotEquals(new UUID(0, 0), origin.actorId(), origin.toString());
        }
        assertEquals(everyOrigin().size(), ids.size());
    }

    @Test
    void anActorWithoutAnOriginIsUnrecognized() {
        assertEquals(CommandOrigin.unrecognized(), CommandOrigin.of(mock(CommandActor.class)));
        assertEquals(CommandOrigin.player(issuer), CommandOrigin.of(new FakeCommandActor(issuer, "Player")));
        assertEquals(CommandOrigin.networkConsole(), CommandOrigin.of(new FakeNetworkConsole()));
    }

    private List<CommandOrigin> everyOrigin() {
        return Arrays.asList(CommandOrigin.player(issuer), CommandOrigin.serverConsole(), CommandOrigin.remoteConsole(),
                CommandOrigin.networkConsole(), CommandOrigin.indirectConsole(), CommandOrigin.function(), CommandOrigin.commandBlock(),
                CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), CommandOrigin.unrecognized());
    }
}
