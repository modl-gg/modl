package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.text.ChatText;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SpigotDisconnectsTest {
    private final SpigotDisconnects disconnects = TestChats.disconnects();

    @Test
    void theSpigot188ApiKicksWithTheLegacyText() {
        Player player = mock(Player.class);

        disconnects.kick(player, ChatText.fromMarkup("<red>Banned <click:open_url:https://example.com>appeal</click>"));

        verify(player).kickPlayer("\u00a7cBanned appeal");
    }

    @Test
    @SuppressWarnings("deprecation")
    void theSpigot188ApiRefusesTheLoginWithTheLegacyText() throws Exception {
        AsyncPlayerPreLoginEvent event = new AsyncPlayerPreLoginEvent("modltester", InetAddress.getByName("203.0.113.7"),
                UUID.fromString("123e4567-e89b-12d3-a456-426614174000"));

        disconnects.refuse(event, ChatText.fromLegacy("&cYou are banned"));

        assertEquals(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, event.getLoginResult());
        assertEquals("\u00a7cYou are banned", event.getKickMessage());
    }
}
