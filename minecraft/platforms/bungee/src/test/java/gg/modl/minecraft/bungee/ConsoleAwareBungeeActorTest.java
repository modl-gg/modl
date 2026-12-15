package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.CommandOrigin;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConsoleAwareBungeeActorTest {
    private final CommandSender console = mock(CommandSender.class);

    @Test
    void aPlayerIsThatPlayer() {
        ProxiedPlayer player = mock(ProxiedPlayer.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);

        assertEquals(CommandOrigin.player(id), ConsoleAwareBungeeActor.originOf(player, console));
    }

    @Test
    void theProxyConsoleIsTheServerConsole() {
        assertEquals(CommandOrigin.serverConsole(), ConsoleAwareBungeeActor.originOf(console, console));
    }

    @Test
    void anyOtherSenderIsUnrecognized() {
        assertEquals(CommandOrigin.unrecognized(), ConsoleAwareBungeeActor.originOf(mock(CommandSender.class), console));
    }
}
