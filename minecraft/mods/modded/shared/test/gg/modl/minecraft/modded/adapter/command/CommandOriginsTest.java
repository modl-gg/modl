package gg.modl.minecraft.modded.adapter.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.modded.adapter.GameBootstrap;
import gg.modl.minecraft.modded.adapter.compat.PlayerCommandSources;
import gg.modl.minecraft.modded.adapter.compat.TestPlayers;
import net.minecraft.commands.CommandSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CommandOriginsTest {
    private final UUID id = UUID.randomUUID();
    private final MinecraftServer server = mock(MinecraftServer.class);
    private final PlayerList players = mock(PlayerList.class);
    private ServerPlayer online = TestPlayers.withId(id);

    @BeforeAll
    static void bootstrap() {
        GameBootstrap.run();
    }

    @BeforeEach
    void connectOnePlayer() {
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayer(id)).thenReturn(online);
        when(players.getPlayers()).thenReturn(List.of(online));
    }

    @Test
    void theConnectedPlayerRunningItsOwnCommandIsThatPlayer() {
        assertEquals(CommandOrigin.player(id), originOf(PlayerCommandSources.of(online), online));
    }

    @Test
    void aPlayerTheServerDoesNotListIsNoPlayer() {
        ServerPlayer detached = TestPlayers.withId(UUID.randomUUID());

        assertEquals(CommandOrigin.executedAs(CommandOrigin.unrecognized(), null), originOf(PlayerCommandSources.of(detached), detached));
        assertEquals(CommandOrigin.unrecognized(), originOf(PlayerCommandSources.of(detached), null));
    }

    @Test
    void aPlayerObjectThatSharesAConnectedPlayersIdIsNoPlayer() {
        ServerPlayer impostor = TestPlayers.withId(id);

        assertEquals(CommandOrigin.executedAs(CommandOrigin.unrecognized(), null), originOf(PlayerCommandSources.of(impostor), impostor));
        assertEquals(CommandOrigin.unrecognized(), originOf(PlayerCommandSources.of(impostor), null));
    }

    @Test
    void executeAsAPlayerTheServerDoesNotListActsAsNoPlayer() {
        ServerPlayer detached = TestPlayers.withId(UUID.randomUUID());

        assertEquals(CommandOrigin.executedAs(CommandOrigin.indirectConsole(), null), originOf(server, detached));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.indirectConsole(), id), originOf(server, online));
    }

    private CommandOrigin originOf(CommandSource source, @Nullable ServerPlayer executor) {
        return CommandOriginClassifier.classify(CommandOrigins.factsOf(source, executor, server));
    }
}
