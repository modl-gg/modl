package gg.modl.minecraft.spigot;

import gg.modl.minecraft.api.AbstractPlayer;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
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

            assertNull(platform.getAbstractPlayer("Ste", false));
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void theExactNameMatchesTheOnlinePlayer() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayerExact("steve")).thenReturn(steve);

            AbstractPlayer found = platform.getAbstractPlayer("steve", false);

            assertNotNull(found);
            assertEquals(steveId, found.getUuid());
            assertEquals("Steve", found.getUsername());
        }
    }
}
