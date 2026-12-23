package gg.modl.minecraft.spigot;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.spigot.command.SignCommands;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class SpigotPlatformNameLookupTest {

    private final SpigotPlatform platform = new SpigotPlatform(mock(JavaPlugin.class),
            Logger.getLogger(SpigotPlatformNameLookupTest.class.getName()), new File("build"), "test",
            ProxyForwarding.NONE, TestChats.chat(), TestChats.disconnects(), SignCommands.byFrames());
    private final Player steve = mock(Player.class);
    private final UUID steveId = UUID.randomUUID();

    SpigotPlatformNameLookupTest() {
        when(steve.getUniqueId()).thenReturn(steveId);
        when(steve.getName()).thenReturn("Steve");
        when(steve.isOnline()).thenReturn(true);
    }

    @Test
    @SuppressWarnings("deprecation")
    void aNamePrefixDoesNotMatchAnOnlinePlayer() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer("Ste")).thenReturn(steve);
            bukkit.when(() -> Bukkit.getPlayerExact("Ste")).thenReturn(null);

            assertNull(platform.getAbstractPlayer("Ste"));
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void theExactNameMatchesTheOnlinePlayer() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayerExact("steve")).thenReturn(steve);

            AbstractPlayer found = platform.getAbstractPlayer("steve");

            assertNotNull(found);
            assertEquals(steveId, found.getUuid());
            assertEquals("Steve", found.getUsername());
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void aPlayerWhoPlayedHereBeforeIsAKnownProfileWithThisServersUuid() {
        UUID offlineId = UUID.randomUUID();
        OfflinePlayer known = mock(OfflinePlayer.class);
        when(known.hasPlayedBefore()).thenReturn(true);
        when(known.getUniqueId()).thenReturn(offlineId);
        when(known.getName()).thenReturn("Steve");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getOfflinePlayer("steve")).thenReturn(known);

            AbstractPlayer found = platform.localProfileBlocking("steve");

            assertNotNull(found);
            assertEquals(offlineId, found.getUuid());
            assertEquals("Steve", found.getUsername());
            assertFalse(found.isOnline());
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void aPlayerWhoNeverPlayedHereIsNoKnownProfile() {
        OfflinePlayer stranger = mock(OfflinePlayer.class);
        when(stranger.hasPlayedBefore()).thenReturn(false);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getOfflinePlayer("Stranger")).thenReturn(stranger);

            assertNull(platform.localProfileBlocking("Stranger"));
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void aServerThatAuthenticatesPlayersLooksUpNoKnownProfile() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlineMode).thenReturn(true);

            assertNull(platform.localProfileBlocking("Steve"));
            bukkit.verify(() -> Bukkit.getOfflinePlayer("Steve"), never());
        }
    }
}
