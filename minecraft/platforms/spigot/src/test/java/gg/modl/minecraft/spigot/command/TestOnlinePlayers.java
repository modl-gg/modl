package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.ConnectedPlayers;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class TestOnlinePlayers implements ConnectedPlayers<Player> {
    private final Map<UUID, Player> players = new HashMap<>();

    public Player join(UUID id) {
        Player player = notConnected(id);
        players.put(id, player);
        return player;
    }

    public Player join(Player player) {
        players.put(player.getUniqueId(), player);
        return player;
    }

    public static Player notConnected(UUID id) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        return player;
    }

    @Override
    public @Nullable Player connected(UUID id) {
        return players.get(id);
    }
}
