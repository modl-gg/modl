package gg.modl.minecraft.spigot;

import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class VanillaLoginRefusalsTest {
    private static final String NAME = "Steve";
    private static final String HOST = "203.0.113.7";

    private final UUID uuid = UUID.randomUUID();
    private final OfflinePlayer player = mock(OfflinePlayer.class);
    private final BanList nameBans = mock(BanList.class);
    private final BanList ipBans = mock(BanList.class);
    private final VanillaLoginRefusals refusals = new VanillaLoginRefusals(Runnable::run);
    private InetAddress address;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void installServer() throws Exception {
        address = InetAddress.getByName(HOST);
        when(player.getName()).thenReturn(NAME);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getOfflinePlayer(uuid)).thenReturn(player);
        bukkit.when(Bukkit::hasWhitelist).thenReturn(false);
        bukkit.when(() -> Bukkit.getBanList(BanList.Type.NAME)).thenReturn(nameBans);
        bukkit.when(() -> Bukkit.getBanList(BanList.Type.IP)).thenReturn(ipBans);
    }

    @AfterEach
    void removeServer() {
        bukkit.close();
    }

    @Test
    void anExpiredNameBanDoesNotRefuse() {
        BanEntry expired = entryExpiring(Instant.now().minus(Duration.ofHours(1)));
        when(nameBans.getBanEntry(NAME)).thenReturn(expired);

        assertFalse(refusals.refuses(uuid, address));
    }

    @Test
    void aPermanentNameBanRefuses() {
        BanEntry permanent = mock(BanEntry.class);
        when(nameBans.getBanEntry(NAME)).thenReturn(permanent);

        assertTrue(refusals.refuses(uuid, address));
    }

    @Test
    void aNameBanThatHasNotExpiredRefuses() {
        BanEntry temporary = entryExpiring(Instant.now().plus(Duration.ofHours(1)));
        when(nameBans.getBanEntry(NAME)).thenReturn(temporary);

        assertTrue(refusals.refuses(uuid, address));
    }

    @Test
    void anExpiredAddressBanDoesNotRefuse() {
        BanEntry expired = entryExpiring(Instant.now().minus(Duration.ofHours(1)));
        when(ipBans.getBanEntry(HOST)).thenReturn(expired);

        assertFalse(refusals.refuses(uuid, address));
    }

    @Test
    void anAddressBanInForceRefuses() {
        BanEntry permanent = mock(BanEntry.class);
        when(ipBans.getBanEntry(HOST)).thenReturn(permanent);

        assertTrue(refusals.refuses(uuid, address));
    }

    @Test
    void aPlayerMissingFromTheWhitelistIsRefused() {
        bukkit.when(Bukkit::hasWhitelist).thenReturn(true);
        when(player.isWhitelisted()).thenReturn(false);
        when(player.isOp()).thenReturn(false);

        assertTrue(refusals.refuses(uuid, address));
    }

    private static BanEntry entryExpiring(Instant expiry) {
        BanEntry entry = mock(BanEntry.class);
        when(entry.getExpiration()).thenReturn(Date.from(expiry));
        return entry;
    }
}
