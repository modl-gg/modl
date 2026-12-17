package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSource;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class TestPlayers {
    private TestPlayers() {
    }

    public static ServerPlayer withId(UUID id) {
        ServerPlayer player = mock(ServerPlayer.class);
        CommandSource source = mock(CommandSource.class);
        when(player.getUUID()).thenReturn(id);
        when(player.commandSource()).thenReturn(source);
        return player;
    }
}
