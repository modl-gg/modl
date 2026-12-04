package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.connection.ProxyForwarding;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class SpigotPlatformBroadcastTest {

    private static final String TRANSLATED = Colors.get("&c[Admin: slowed chat to 5s]");

    private final SpigotPlatform platform = new SpigotPlatform(mock(JavaPlugin.class),
            Logger.getLogger(SpigotPlatformBroadcastTest.class.getName()), new File("build"), "test",
            ProxyForwarding.NONE);
    private final Player owner = mock(Player.class);
    private final Player bystander = mock(Player.class);
    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);

    @Test
    void everyOnlinePlayerAndTheConsoleReceiveTheBroadcastOnce() {
        Collection<Player> online = Arrays.asList(owner, bystander);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(invocation -> online);
            bukkit.when(Bukkit::getConsoleSender).thenReturn(console);

            platform.broadcast("&c[Admin: slowed chat to 5s]");

            verify(owner, times(1)).sendMessage(TRANSLATED);
            verify(bystander, times(1)).sendMessage(TRANSLATED);
            verify(console, times(1)).sendMessage(TRANSLATED);
            bukkit.verify(() -> Bukkit.broadcastMessage(anyString()), never());
        }
    }

    @Test
    void aBroadcastWithNobodyOnlineStillReachesTheConsole() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(invocation -> Collections.<Player>emptyList());
            bukkit.when(Bukkit::getConsoleSender).thenReturn(console);

            platform.broadcast("TgtF13 has been banned.");

            verify(console, times(1)).sendMessage("TgtF13 has been banned.");
        }
    }
}
