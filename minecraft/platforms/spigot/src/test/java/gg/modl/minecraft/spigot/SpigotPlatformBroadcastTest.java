package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.spigot.command.SignCommands;
import net.md_5.bungee.api.chat.BaseComponent;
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
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class SpigotPlatformBroadcastTest {

    private static final String TRANSLATED = "\u00a7c[Admin: slowed chat to 5s]";

    private final SpigotPlatform platform = new SpigotPlatform(mock(JavaPlugin.class),
            Logger.getLogger(SpigotPlatformBroadcastTest.class.getName()), new File("build"), "test",
            ProxyForwarding.NONE, TestChats.chat(), TestChats.disconnects(), SignCommands.byFrames());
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

            ReceivedChat ownerChat = ReceivedChat.of(owner);
            ReceivedChat bystanderChat = ReceivedChat.of(bystander);

            platform.broadcast(ChatText.fromLegacy("&c[Admin: slowed chat to 5s]"));

            assertEquals(Collections.singletonList(TRANSLATED), legacyLines(ownerChat));
            assertEquals(Collections.singletonList(TRANSLATED), legacyLines(bystanderChat));
            verify(owner, never()).sendMessage(anyString());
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

            platform.broadcast(ChatText.fromLegacy("TgtF13 has been banned."));

            verify(console, times(1)).sendMessage("TgtF13 has been banned.");
        }
    }

    private static List<String> legacyLines(ReceivedChat chat) {
        return chat.messages().stream().map(message -> BaseComponent.toLegacyText(message)).collect(Collectors.toList());
    }
}
