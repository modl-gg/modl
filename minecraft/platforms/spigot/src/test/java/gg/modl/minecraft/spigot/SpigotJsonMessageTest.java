package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.spigot.command.SignCommands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpigotJsonMessageTest {
    private final SpigotPlatform platform = new SpigotPlatform(mock(JavaPlugin.class),
            Logger.getLogger(SpigotJsonMessageTest.class.getName()), new File("build"), "test",
            ProxyForwarding.NONE, SignCommands.byFrames());
    private final Player player = mock(Player.class);
    private final UUID playerId = UUID.randomUUID();

    SpigotJsonMessageTest() {
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.isOnline()).thenReturn(true);
    }

    @Test
    void anUnparseableMessageIsDropped() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(player);

            platform.sendJsonMessage(playerId, "{\"text\":");

            verify(player, never()).spigot();
        }
    }

    @Test
    void aParseableMessageReachesThePlayer() {
        Player.Spigot spigot = mock(Player.Spigot.class);
        when(player.spigot()).thenReturn(spigot);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(player);

            platform.sendJsonMessage(playerId, "{\"text\":\"hello\"}");

            verify(player).spigot();
        }
    }
}
