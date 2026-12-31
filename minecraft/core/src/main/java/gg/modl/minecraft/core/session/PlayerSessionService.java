package gg.modl.minecraft.core.session;

import gg.modl.minecraft.core.chat.live.ChatScreeningNotice;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.ChatInputManager;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.login.Admission;
import gg.modl.minecraft.core.login.Admissions;
import gg.modl.minecraft.core.login.LoginMessages;
import gg.modl.minecraft.core.login.LoginSkins;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.network.LeftNetworkOutcome;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.staff.Staff2faService;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Futures;
import lombok.Builder;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@Builder
public final class PlayerSessionService {
    private static final CompletableFuture<Void> SETTLED = CompletableFuture.completedFuture(null);

    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final @Nullable Staff2faService staff2faService;
    private final SyncService syncService;
    private final HttpClientHolder httpClientHolder;
    private final ModerationSessionService moderation;
    private final CachedProfileRegistry registry;
    private final StaffAudience verifiedStaff;
    private final Admissions admissions;
    private final LoginSkins loginSkins;
    private final LoginMessages messages;
    private final SessionRecorder recorder;
    private final ChatInputManager chatInput;
    private final Supplier<@Nullable ReplayService> replays;
    private final ChatScreeningNotice screeningNotice;
    private final LiveChatRules liveRules;

    public CompletableFuture<Void> handlePlayerJoin(UUID uuid, String playerName, PlayerConnection connection) {
        if (!platform.isOnline(uuid)) return SETTLED;
        Admission admission = admissions.take(uuid);
        if (admission == null) {
            platform.getLogger().warning(playerName + " joined without passing modl's login check, so modl disconnected "
                    + "them; another plugin allowed a login that was refused before modl checked their bans.");
            platform.kick(connection, messages.notChecked());
            return SETTLED;
        }

        CachedProfile profile = registry.createProfile(uuid, connection);
        List<SimplePunishment> admitted = admission.getPunishments().mutes();
        profile.mutes().admit(admitted);
        MuteLedger.Snapshot admittedMutes = profile.mutes().snapshot();
        liveRules.joined(uuid, admission.getFirstSeenAt());
        startStaffSession(uuid, playerName);
        cacheSkinTexture(uuid);
        screeningNotice.joined(uuid);
        syncService.tellAppealCodesAfterJoin(uuid, admission.getAppealCodes());
        return recorder.recordJoin(new SessionRecorder.Joining(uuid, playerName, connection, profile,
                admission.getRequest(), admittedMutes, admission.getAppealCodes()));
    }

    public void adoptConnectedPlayers() {
        for (ConnectedPlayer player : platform.getConnectedPlayers()) {
            UUID uuid = player.getUuid();
            if (registry.hasProfile(uuid)) continue;
            CachedProfile profile = registry.createProfile(uuid, player.getConnection());
            startStaffVerification(uuid);
            screeningNotice.joined(uuid);
            PlayerLoginRequest request = new PlayerLoginRequest(uuid.toString(), player.getUsername(),
                    player.getIpAddress(), loginSkins.skinHashAtLogin(uuid, platform.getPlayerSkinTexture(uuid)),
                    platform.getServerName());
            Futures.ignoreResult(recorder.recordJoin(new SessionRecorder.Joining(uuid, player.getUsername(),
                    player.getConnection(), profile, request, profile.mutes().snapshot(),
                    Collections.<WaitingAppealCode>emptyList())), platform.getLogger());
        }
    }

    public void handlePlayerDisconnect(UUID uuid, String playerName, PlayerConnection connection) {
        CachedProfile profile = registry.ownedProfile(uuid, connection);
        if (profile == null) return;

        recorder.recordDisconnect(uuid, profile);

        if (verifiedStaff.includes(uuid)) {
            String displayName = cache.getDisplayName(uuid, playerName);
            platform.staffBroadcast(localeManager.text("staff_notifications.leave",
                    mapOf("staff", displayName, "in-game-name", playerName)));
        }
        if (PermissionUtil.isStaff(uuid, cache)) {
            Futures.ignoreResult(httpClientHolder.getClient().reportStaffDisconnect(uuid.toString()), platform.getLogger());
        }

        releaseModerationState(playerName, moderation.playerLeftNetwork(uuid));

        ReplayService replayService = replays.get();
        if (replayService != null) {
            replayService.onPlayerDisconnect(uuid);
        }

        registry.destroyProfile(uuid, connection);
        cache.setOffline(uuid);
        chatInput.clearOnDisconnect(uuid);
        liveRules.forget(uuid);
        screeningNotice.left(uuid);
    }

    private void startStaffVerification(UUID uuid) {
        if (staff2faService != null && staff2faService.isEnabled() && PermissionUtil.isStaff(uuid, cache)) {
            staff2faService.onStaffJoin(uuid);
            syncService.runBaselineFetch("staff 2FA check at join");
        }
    }

    private void startStaffSession(UUID uuid, String playerName) {
        startStaffVerification(uuid);
        if (verifiedStaff.includes(uuid)) {
            String panelName = cache.getStaffDisplayName(uuid);
            if (panelName == null) panelName = playerName;
            platform.staffBroadcast(localeManager.text("staff_notifications.join",
                    mapOf("staff", panelName, "in-game-name", playerName, "server", platform.getServerName())));
        }
    }

    private void cacheSkinTexture(UUID uuid) {
        Futures.whenSucceeded(loginSkins.textureAtJoin(uuid, platform.getPlayerSkinTexture(uuid)), texture -> {
            if (texture != null) cache.cacheSkinTexture(uuid, texture);
        }, platform.getLogger());
    }

    private void releaseModerationState(String playerName, LeftNetworkOutcome left) {
        if (left.isFrozen()) {
            platform.staffBroadcast(localeManager.text("freeze.logout_notification", mapOf("player", playerName)));
        }
        ChatText targetLeft = localeManager.text("target.target_left", mapOf("player", playerName));
        for (UUID staff : left.getStaffWhoseTargetLeft()) platform.sendMessage(staff, targetLeft);
    }
}
