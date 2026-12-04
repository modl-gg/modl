package gg.modl.minecraft.core.session;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.request.PlayerDisconnectRequest;
import gg.modl.minecraft.api.http.response.PlayerLoginResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.LoginCache;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.config.ConfigManager.Staff2faConfig;
import gg.modl.minecraft.core.config.ConfigurationReload;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.core.login.LoginService;
import gg.modl.minecraft.core.login.PlayerNotificationMapper;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.service.sync.SyncService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PlayerSessionServiceTest {
    private static final String JOIN = "joined", LEAVE = "left", FROZEN_LEFT = "frozen player left";

    private final UUID player = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();
    private final FakePlatform platform = new FakePlatform()
            .register(new AbstractPlayer(player, "Alex", true))
            .register(new AbstractPlayer(staff, "Mod", true));
    private final CachedProfileRegistry registry = new CachedProfileRegistry();
    private final Cache cache = new Cache(registry);
    private final MapLocaleManager locale = new MapLocaleManager()
            .put("staff_notifications.join", JOIN)
            .put("staff_notifications.leave", LEAVE)
            .put("freeze.logout_notification", FROZEN_LEFT)
            .put("target.target_left", "target left");
    private final SyncService syncService = mock(SyncService.class);
    private final LoginCache loginCache = new LoginCache();
    private final ModerationSessionService moderation = new ModerationSessionService();
    private final RecordingClient client = new RecordingClient();
    private PluginServices services;

    @AfterEach
    void tearDown() {
        loginCache.shutdown();
        if (services != null) PluginServices.uninstall(services);
    }

    @Test
    void theLoginResponseNotificationsAndMuteAreCachedBeforePendingNotificationsAreDelivered() {
        PlayerSessionService sessions = sessions(false);
        SimplePunishment mute = new SimplePunishment("MUTE", "MUTE", null, "Spam", "mute-1",
                null, null, null, true, 1, false);
        loginCache.cacheLoginResult(player, new PlayerLoginResponse(Collections.singletonList(mute),
                Collections.singletonList(notification("notification-1")), null, 200), null);
        AtomicInteger pendingAtDelivery = new AtomicInteger(-1);
        doAnswer(invocation -> {
            pendingAtDelivery.set(registry.getProfile(player).getPendingNotifications().size());
            return null;
        }).when(syncService).deliverPendingNotifications(player);

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object()));

        verify(syncService).deliverPendingNotifications(player);
        assertEquals(1, pendingAtDelivery.get());
        CachedProfile profile = registry.getProfile(player);
        assertNotNull(profile);
        assertSame(mute, profile.getActiveMute());
        assertNull(loginCache.takeLoginResult(player));
    }

    @Test
    void anUnverifiedStaffMemberJoinsAndLeavesWithoutAnnouncements() {
        PlayerSessionService sessions = sessions(true);
        PlayerConnection connection = PlayerConnection.of(new Object());

        sessions.handlePlayerJoin(staff, "Mod", connection);
        sessions.handlePlayerDisconnect(staff, "Mod", connection);

        assertFalse(platform.staffBroadcasts().contains(JOIN));
        assertFalse(platform.staffBroadcasts().contains(LEAVE));
        assertEquals(Collections.singletonList(staff.toString()), client.staffDisconnects);
    }

    @Test
    void aStaffMemberJoiningWithStaff2faHasTheirTrustedSessionChecked() {
        PlayerSessionService sessions = sessions(true);

        sessions.handlePlayerJoin(staff, "Mod", PlayerConnection.of(new Object()));

        verify(syncService).runBaselineFetch(anyString());
        assertFalse(services.getStaff2faService().isAuthenticated(staff));
    }

    @Test
    void aPlayerJoiningWithStaff2faNeedsNoSessionCheck() {
        PlayerSessionService sessions = sessions(true);

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object()));

        verify(syncService, never()).runBaselineFetch(anyString());
    }

    @Test
    void aStaffMemberJoiningWithoutStaff2faNeedsNoSessionCheck() {
        PlayerSessionService sessions = sessions(false);

        sessions.handlePlayerJoin(staff, "Mod", PlayerConnection.of(new Object()));

        verify(syncService, never()).runBaselineFetch(anyString());
    }

    @Test
    void aVerifiedStaffMemberLeavingIsAnnounced() {
        PlayerSessionService sessions = sessions(true);
        PlayerConnection connection = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(staff, "Mod", connection);
        services.getStaff2faService().verifyConnection(staff, "203.0.113.7", "203.0.113.7");

        sessions.handlePlayerDisconnect(staff, "Mod", connection);

        assertTrue(platform.staffBroadcasts().contains(LEAVE));
        assertEquals(Collections.singletonList(staff.toString()), client.staffDisconnects);
    }

    @Test
    void aStaleDisconnectLeavesTheNewerSessionInPlace() {
        PlayerSessionService sessions = sessions(false);
        PlayerConnection first = PlayerConnection.of(new Object());
        PlayerConnection second = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", first);
        sessions.handlePlayerJoin(player, "Alex", second);
        CachedProfile live = registry.getProfile(player);
        moderation.freeze(player, staff);

        sessions.handlePlayerDisconnect(player, "Alex", first);

        assertSame(live, registry.getProfile(player));
        assertTrue(moderation.isFrozen(player));
        assertTrue(client.disconnects.isEmpty());
        assertFalse(platform.staffBroadcasts().contains(FROZEN_LEFT));

        sessions.handlePlayerDisconnect(player, "Alex", second);

        assertNull(registry.getProfile(player));
        assertEquals(Collections.singletonList(player.toString()), client.disconnects);
        assertTrue(platform.staffBroadcasts().contains(FROZEN_LEFT));
    }

    @Test
    void aFrozenPlayerWhoLeavesAndRejoinsIsStillFrozen() {
        PlayerSessionService sessions = sessions(false);
        PlayerConnection first = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", first);
        moderation.freeze(player, staff);

        sessions.handlePlayerDisconnect(player, "Alex", first);
        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object()));

        assertTrue(platform.staffBroadcasts().contains(FROZEN_LEFT));
        assertTrue(moderation.isFrozen(player));
        assertEquals(staff, moderation.snapshot().getState().getFrozen().get(player).getStaff());
    }

    private PlayerSessionService sessions(boolean twoFactor) {
        cache.cacheStaffPermissions(staff, "Mod", "staff-1", "Moderator", new ArrayList<>());
        Staff2faService staff2fa = new Staff2faService(registry, new Staff2faConfig(twoFactor));
        services = new PluginServices(cache, locale, staff2fa, TestPluginServices.runningGate(cache, locale), null,
                new ChatInputManager(platform, locale), null, null, PanelUrl.of("https://panel.example.com"), null,
                new ConfigurationReload(Runnable::run, locale, cache, () -> { }));
        PluginServices.install(services);
        LoginService loginService = new LoginService(locale, syncService, cache, null, null,
                new PlayerNotificationMapper(new RecordingPluginLogger()));
        return new PlayerSessionService(platform, cache, locale, staff2fa, syncService,
                TestHttpClients.connected(client), loginCache, moderation, registry, loginService, services);
    }

    private static Map<String, Object> notification(String id) {
        Map<String, Object> data = new HashMap<>();
        data.put("id", id);
        data.put("message", "Staff replied to your ticket");
        data.put("type", "TICKET_REPLY");
        return data;
    }

    private static final class RecordingClient extends FakeModlHttpClient {
        private final List<String> disconnects = new CopyOnWriteArrayList<>();
        private final List<String> staffDisconnects = new CopyOnWriteArrayList<>();

        @Override
        public CompletableFuture<Void> playerDisconnect(PlayerDisconnectRequest request) {
            disconnects.add(request.getMinecraftUuid());
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> reportStaffDisconnect(String minecraftUuid) {
            staffDisconnects.add(minecraftUuid);
            return CompletableFuture.completedFuture(null);
        }
    }
}
