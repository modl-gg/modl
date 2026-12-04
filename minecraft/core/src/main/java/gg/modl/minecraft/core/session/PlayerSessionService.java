package gg.modl.minecraft.core.session;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.login.LoginService;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.PlayerDisconnectRequest;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.LoginCache;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.network.LeftNetworkOutcome;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.service.sync.SyncService;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.util.Futures;

import java.util.UUID;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class PlayerSessionService {
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final Staff2faService staff2faService;
    private final SyncService syncService;
    private final HttpClientHolder httpClientHolder;
    private final LoginCache loginCache;
    private final ModerationSessionService moderation;
    private final CachedProfileRegistry registry;
    private final LoginService loginService;
    private final StaffAudience verifiedStaff;

    public PlayerSessionService(Platform platform, Cache cache, LocaleManager localeManager,
                                Staff2faService staff2faService, SyncService syncService,
                                HttpClientHolder httpClientHolder, LoginCache loginCache,
                                ModerationSessionService moderation, CachedProfileRegistry registry,
                                LoginService loginService, StaffAudience verifiedStaff) {
        this.platform = platform;
        this.cache = cache;
        this.localeManager = localeManager;
        this.staff2faService = staff2faService;
        this.syncService = syncService;
        this.httpClientHolder = httpClientHolder;
        this.loginCache = loginCache;
        this.moderation = moderation;
        this.registry = registry;
        this.loginService = loginService;
        this.verifiedStaff = verifiedStaff;
    }

    public void handlePlayerJoin(UUID uuid, String playerName, PlayerConnection connection) {
        if (!platform.isOnline(uuid)) {
            return;
        }

        registry.createProfile(uuid, connection);
        LoginCache.CachedLoginResult login = loginCache.takeLoginResult(uuid);
        if (login != null) loginService.cacheLoginData(uuid, login.getResponse());

        if (staff2faService != null && staff2faService.isEnabled() && PermissionUtil.isStaff(uuid, cache)) {
            staff2faService.onStaffJoin(uuid);
            syncService.runBaselineFetch("staff 2FA check at join");
        }

        if (verifiedStaff.includes(uuid)) {
            String panelName = cache.getStaffDisplayName(uuid);
            if (panelName == null) panelName = playerName;
            platform.staffBroadcast(localeManager.getMessage("staff_notifications.join",
                    mapOf("staff", panelName, "in-game-name", playerName, "server", platform.getServerName())));
        }

        syncService.deliverPendingNotifications(uuid);
    }

    public void handlePlayerDisconnect(UUID uuid, String playerName, PlayerConnection connection) {
        if (registry.isSuperseded(uuid, connection)) return;

        ModlHttpClient httpClient = httpClientHolder.getClient();

        Futures.ignoreResult(httpClient.playerDisconnect(new PlayerDisconnectRequest(uuid.toString())), platform.getLogger());

        if (verifiedStaff.includes(uuid)) {
            String displayName = cache.getDisplayName(uuid, playerName);
            platform.staffBroadcast(localeManager.getMessage("staff_notifications.leave",
                    mapOf("staff", displayName, "in-game-name", playerName)));
        }
        if (PermissionUtil.isStaff(uuid, cache)) {
            Futures.ignoreResult(httpClient.reportStaffDisconnect(uuid.toString()), platform.getLogger());
        }

        releaseModerationState(playerName, moderation.playerLeftNetwork(uuid));

        ReplayService replayService = PluginServices.replay();
        if (replayService != null) {
            replayService.onPlayerDisconnect(uuid);
        }

        registry.destroyProfile(uuid, connection);
        cache.setOffline(uuid);
        PluginServices.chatInput().clearOnDisconnect(uuid);
    }

    private void releaseModerationState(String playerName, LeftNetworkOutcome left) {
        if (left.isFrozen()) {
            platform.staffBroadcast(localeManager.getMessage("freeze.logout_notification", mapOf("player", playerName)));
        }
        String targetLeft = localeManager.getMessage("target.target_left", mapOf("player", playerName));
        for (UUID staff : left.getStaffWhoseTargetLeft()) platform.sendMessage(staff, targetLeft);
    }
}
