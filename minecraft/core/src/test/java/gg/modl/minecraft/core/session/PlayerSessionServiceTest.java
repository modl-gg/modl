package gg.modl.minecraft.core.session;

import gg.modl.minecraft.core.voice.capture.VoiceCaptureLimiter;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerDisconnectRequest;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.ActivePunishments;
import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.PlayerNotificationType;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.chat.live.ChatScreeningNotice;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.chat.live.LiveRuleSets;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.config.ConfigManager.Staff2faConfig;
import gg.modl.minecraft.core.config.ConfigurationReload;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.chat.ChatInputManager;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.login.Admission;
import gg.modl.minecraft.core.login.Admissions;
import gg.modl.minecraft.core.login.LoginMessages;
import gg.modl.minecraft.core.login.LoginSkins;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.staff.Staff2faService;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PlayerSessionServiceTest {
    private static final String JOIN = "joined", LEAVE = "left", FROZEN_LEFT = "frozen player left",
            NOT_CHECKED = "not checked", UNVERIFIABLE = "could not be checked", SCREENED = "chat is screened";
    private static final long SESSION_STARTED_AT = 1_700_000_000_000L;

    private final LiveChatRules liveRules = new LiveChatRules();
    private final UUID player = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();
    private final FakePlatform platform = new FakePlatform()
            .register(new AbstractPlayer(player, "Alex", true))
            .register(new AbstractPlayer(staff, "Mod", true));
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final MapLocaleManager locale = new MapLocaleManager()
            .put("staff_notifications.join", JOIN)
            .put("staff_notifications.leave", LEAVE)
            .put("freeze.logout_notification", FROZEN_LEFT)
            .put("target.target_left", "target left")
            .put("api_errors.login_check_skipped", NOT_CHECKED)
            .put("live.screening_notice", SCREENED)
            .put("punishments.appeal_code", "Appeal code for #{id}: {code}")
            .put("api_errors.ban_check_failed", UNVERIFIABLE);
    private final SyncService syncService = mock(SyncService.class);
    private final Admissions admissions = new Admissions();
    private final ModerationSessionService moderation = new ModerationSessionService();
    private final RecordingClient client = new RecordingClient();
    private List<WaitingAppealCode> appealCodes = Collections.emptyList();
    private final ManualScheduledExecutor retries = new ManualScheduledExecutor();
    private final ChatInputManager chatInput = new ChatInputManager(platform, locale);
    private final ChatScreeningNotice screeningNotice = new ChatScreeningNotice(platform, locale,
            PanelUrl.of("https://panel.example.com"));
    private @Nullable ReplayService replayService;
    private PluginServices services;
    private SessionRecorder recorder;

    @AfterEach
    void tearDown() {
        if (recorder != null) recorder.shutdown();
        if (services != null) PluginServices.uninstall(services);
    }

    @Test
    void anAdmittedJoinAppliesTheCheckedMuteAndRecordsTheSessionWithTheCheckedRequest() {
        PlayerSessionService sessions = sessions(false);
        SimplePunishment mute = mute();
        PlayerLoginRequest request = admit(player, "Alex", mute);
        client.respondWith(CompletableFuture.completedFuture(new PlayerJoinResponse(
                new ActivePunishments(Collections.singletonList(mute)),
                Collections.singletonList(notification("notification-1")), SESSION_STARTED_AT, null)));
        AtomicInteger pendingAtDelivery = new AtomicInteger(-1);
        doAnswer(invocation -> {
            pendingAtDelivery.set(registry.getProfile(player).getPendingNotifications().size());
            return null;
        }).when(syncService).deliverPendingNotifications(player);

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        CachedProfile profile = registry.getProfile(player);
        assertNotNull(profile);
        assertSame(mute, profile.mutes().held(MuteSlot.CHAT));
        assertEquals(Collections.singletonList(request), client.joins);
        assertEquals(1, pendingAtDelivery.get());
        assertTrue(platform.kickedNobody());
    }

    @Test
    void aJoinWithoutAnAdmissionIsDisconnectedAndNeverRecorded() {
        PlayerSessionService sessions = sessions(false);

        PlayerConnection connection = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", connection).join();

        assertEquals(NOT_CHECKED, platform.kickReason(connection));
        assertNull(registry.getProfile(player));
        assertTrue(client.joins.isEmpty());
        assertTrue(platform.recordingLogger().warnings().stream()
                .anyMatch(line -> line.startsWith("Alex joined without passing modl's login check")));
    }

    @Test
    void anAdmissionIsUsedOnlyOnce() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        PlayerConnection first = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", first).join();
        sessions.handlePlayerDisconnect(player, "Alex", first);

        PlayerConnection second = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", second).join();

        assertEquals(NOT_CHECKED, platform.kickReason(second));
    }

    @Test
    void aDisconnectReachesTheCurrentReplayServiceAndDropsPendingChatInput() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        client.respondWith(joined());
        PlayerConnection connection = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", connection).join();
        ReplayService replays = mock(ReplayService.class);
        replayService = replays;
        chatInput.requestInput(player, ChatText.literal("prompt"), typed -> { }, () -> { });

        sessions.handlePlayerDisconnect(player, "Alex", connection);

        verify(replays).onPlayerDisconnect(player);
        assertFalse(chatInput.handleChat(player, "answer"));
    }

    @Test
    void aJoinTheServerRefusesDisconnectsThePlayerAndReportsNoDisconnect() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        client.respondWith(CompletableFuture.completedFuture(
                new PlayerJoinResponse(ActivePunishments.none(), noNotifications(), null, null)));
        PlayerConnection connection = PlayerConnection.of(new Object());

        sessions.handlePlayerJoin(player, "Alex", connection).join();
        sessions.handlePlayerDisconnect(player, "Alex", connection);

        assertEquals(UNVERIFIABLE, platform.kickReason(connection));
        assertTrue(client.disconnects.isEmpty());
    }

    @Test
    void waitingAppealCodesAreToldAfterTheJoin() {
        PlayerSessionService sessions = sessions(false);
        appealCodes = Collections.singletonList(new WaitingAppealCode("mute-1", "K7M2QX"));
        admit(player, "Alex", mute());
        client.respondWith(joined());

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        verify(syncService).tellAppealCodesAfterJoin(player, appealCodes);
        assertTrue(platform.kickedNobody());
    }

    @Test
    void aJoinTheServerRefusesShowsTheWaitingAppealCodesOnTheKickScreen() {
        PlayerSessionService sessions = sessions(false);
        appealCodes = Collections.singletonList(new WaitingAppealCode("ban-1", "K7M2QX"));
        admit(player, "Alex", null);
        client.respondWith(CompletableFuture.completedFuture(
                new PlayerJoinResponse(ActivePunishments.none(), noNotifications(), null, null)));
        PlayerConnection connection = PlayerConnection.of(new Object());

        sessions.handlePlayerJoin(player, "Alex", connection).join();

        assertEquals(UNVERIFIABLE + "\n\nAppeal code for #ban-1: K7M2QX", platform.kickReason(connection));
    }

    @Test
    void aFailedJoinIsRetriedWithoutDisconnectingThePlayer() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        CompletableFuture<PlayerJoinResponse> unavailable = new CompletableFuture<>();
        unavailable.completeExceptionally(new IllegalStateException("panel unavailable"));
        client.respondWith(unavailable);
        client.respondWith(joined());

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        assertEquals(1, client.joins.size());
        retries.advance(SessionRecorder.FIRST_RETRY_MILLIS);
        assertEquals(2, client.joins.size());
        assertTrue(platform.kickedNobody());
    }

    @Test
    void aJoinThePanelRejectsIsNotRetriedAndReportsNoDisconnect() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        CompletableFuture<PlayerJoinResponse> rejected = new CompletableFuture<>();
        rejected.completeExceptionally(new CompletionException(new ApiClientException(400, "invalid request")));
        client.respondWith(rejected);
        PlayerConnection connection = PlayerConnection.of(new Object());

        sessions.handlePlayerJoin(player, "Alex", connection).join();
        sessions.handlePlayerDisconnect(player, "Alex", connection);

        assertEquals(1, client.joins.size());
        assertTrue(client.disconnects.isEmpty());
        assertTrue(platform.kickedNobody());
    }

    @Test
    void theJoinLiftsAMuteThatWasPardonedSinceTheLoginCheck() {
        PlayerSessionService sessions = sessions(false);
        SimplePunishment mute = mute();
        admit(player, "Alex", mute);
        client.respondWith(joined());

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        assertNull(registry.getProfile(player).mutes().held(MuteSlot.CHAT));
    }

    @Test
    void theJoinDoesNotBringBackAMuteIssuedAndPardonedWhileItWasRecorded() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        CompletableFuture<PlayerJoinResponse> pending = new CompletableFuture<>();
        client.respondWith(pending);
        SimplePunishment mute = mute();
        CompletableFuture<Void> joining = sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object()));

        registry.getProfile(player).mutes().apply(mute);
        registry.getProfile(player).mutes().end(mute.getId());
        pending.complete(new PlayerJoinResponse(new ActivePunishments(Collections.singletonList(mute)), noNotifications(),
                SESSION_STARTED_AT, null));
        joining.join();

        assertNull(registry.getProfile(player).mutes().held(MuteSlot.CHAT));
    }

    @Test
    void aDisconnectBeforeTheJoinIsRecordedIsReportedOnceTheSessionStarts() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        CompletableFuture<PlayerJoinResponse> pending = new CompletableFuture<>();
        client.respondWith(pending);
        PlayerConnection connection = PlayerConnection.of(new Object());
        CompletableFuture<Void> joining = sessions.handlePlayerJoin(player, "Alex", connection);

        sessions.handlePlayerDisconnect(player, "Alex", connection);
        assertTrue(client.disconnects.isEmpty());
        pending.complete(joined().join());
        joining.join();

        assertEquals(Collections.singletonList(player + "@" + SESSION_STARTED_AT), client.disconnects);
        assertTrue(platform.kickedNobody());
    }

    @Test
    void playersAlreadyOnlineAreAdoptedWithoutTheLoginCheck() {
        PlayerSessionService sessions = sessions(false);
        PlayerConnection connection = PlayerConnection.of(new Object());
        platform.connect(new ConnectedPlayer(player, "Alex", "203.0.113.7", connection));

        sessions.adoptConnectedPlayers();

        assertNotNull(registry.ownedProfile(player, connection));
        assertEquals(1, client.joins.size());
        assertEquals("203.0.113.7", client.joins.get(0).getIpAddress());
        assertTrue(platform.kickedNobody());
    }

    @Test
    void anAdoptedPlayersMutesAreUnknownUntilTheJoinIsAnswered() {
        PlayerSessionService sessions = sessions(false);
        CompletableFuture<PlayerJoinResponse> pending = new CompletableFuture<>();
        client.respondWith(pending);
        platform.connect(new ConnectedPlayer(player, "Alex", "203.0.113.7", PlayerConnection.of(new Object())));

        sessions.adoptConnectedPlayers();
        assertFalse(registry.getProfile(player).mutes().isKnown());
        pending.complete(new PlayerJoinResponse(new ActivePunishments(Collections.singletonList(mute())), noNotifications(),
                SESSION_STARTED_AT, null));

        assertTrue(registry.getProfile(player).mutes().isKnown());
        assertTrue(registry.getProfile(player).mutes().isChatMuted());
    }

    @Test
    void aJoinThePanelRejectsLeavesAnAdoptedPlayerAbleToChat() {
        PlayerSessionService sessions = sessions(false);
        CompletableFuture<PlayerJoinResponse> rejected = new CompletableFuture<>();
        rejected.completeExceptionally(new ApiClientException(400, "invalid request"));
        client.respondWith(rejected);
        platform.connect(new ConnectedPlayer(player, "Alex", "203.0.113.7", PlayerConnection.of(new Object())));

        sessions.adoptConnectedPlayers();

        assertTrue(registry.getProfile(player).mutes().isKnown());
        assertFalse(registry.getProfile(player).mutes().isChatMuted());
    }

    @Test
    void theFirstVisitOfAnAdoptedPlayerReachesTheLiveChatRules() {
        PlayerSessionService sessions = sessions(false);
        client.respondWith(CompletableFuture.completedFuture(new PlayerJoinResponse(ActivePunishments.none(),
                noNotifications(), SESSION_STARTED_AT, System.currentTimeMillis())));
        platform.connect(new ConnectedPlayer(player, "Alex", "203.0.113.7", PlayerConnection.of(new Object())));
        liveRules.use("r1", LiveRuleSets.flaggedTermsBlockedForNewAccounts(24, "scam"));

        sessions.adoptConnectedPlayers();

        assertTrue(liveRules.evaluate(player, "free scam").blocks());
    }

    @Test
    void stoppingEndsTheRecordedSessionOfEveryPlayerWhoIsStillHere() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();
        client.respondWith(new CompletableFuture<PlayerJoinResponse>());
        admit(staff, "Mod", null);
        CompletableFuture<Void> unanswered = sessions.handlePlayerJoin(staff, "Mod", PlayerConnection.of(new Object()));

        assertFalse(unanswered.isDone());
        recorder.shutdown();

        assertEquals(Collections.singletonList(player + "@" + SESSION_STARTED_AT), client.disconnects);
    }

    @Test
    void aPlayerIsToldOnceAboutScreeningWhenItsSettingsArriveAfterTheJoin() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        PlayerConnection connection = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", connection).join();
        assertEquals(0, screeningNoticesTo(player));

        screening(true);
        screening(false);
        screening(true);

        assertEquals(1, screeningNoticesTo(player));

        sessions.handlePlayerDisconnect(player, "Alex", connection);
        admit(player, "Alex", null);
        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        assertEquals(2, screeningNoticesTo(player));
    }

    @Test
    void anAdoptedPlayerIsToldAboutScreeningTurnedOnLater() {
        PlayerSessionService sessions = sessions(false);
        platform.connect(new ConnectedPlayer(player, "Alex", "203.0.113.7", PlayerConnection.of(new Object())));
        sessions.adoptConnectedPlayers();

        screening(true);

        assertEquals(1, screeningNoticesTo(player));
    }

    @Test
    void aPlayerWhoLeftIsNotToldAboutScreening() {
        PlayerSessionService sessions = sessions(false);
        admit(player, "Alex", null);
        PlayerConnection connection = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(player, "Alex", connection).join();
        sessions.handlePlayerDisconnect(player, "Alex", connection);

        screening(true);

        assertEquals(0, screeningNoticesTo(player));
    }

    @Test
    void anUnverifiedStaffMemberJoinsAndLeavesWithoutAnnouncements() {
        PlayerSessionService sessions = sessions(true);
        admit(staff, "Mod", null);
        PlayerConnection connection = PlayerConnection.of(new Object());

        sessions.handlePlayerJoin(staff, "Mod", connection).join();
        sessions.handlePlayerDisconnect(staff, "Mod", connection);

        assertFalse(platform.staffBroadcasts().contains(JOIN));
        assertFalse(platform.staffBroadcasts().contains(LEAVE));
        assertEquals(Collections.singletonList(staff.toString()), client.staffDisconnects);
    }

    @Test
    void aStaffMemberJoiningWithStaff2faHasTheirTrustedSessionChecked() {
        PlayerSessionService sessions = sessions(true);
        admit(staff, "Mod", null);

        sessions.handlePlayerJoin(staff, "Mod", PlayerConnection.of(new Object())).join();

        verify(syncService).runBaselineFetch(anyString());
        assertFalse(services.getStaff2faService().isAuthenticated(staff));
    }

    @Test
    void aPlayerJoiningWithStaff2faNeedsNoSessionCheck() {
        PlayerSessionService sessions = sessions(true);
        admit(player, "Alex", null);

        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        verify(syncService, never()).runBaselineFetch(anyString());
    }

    @Test
    void aStaffMemberJoiningWithoutStaff2faNeedsNoSessionCheck() {
        PlayerSessionService sessions = sessions(false);
        admit(staff, "Mod", null);

        sessions.handlePlayerJoin(staff, "Mod", PlayerConnection.of(new Object())).join();

        verify(syncService, never()).runBaselineFetch(anyString());
    }

    @Test
    void aVerifiedStaffMemberLeavingIsAnnounced() {
        PlayerSessionService sessions = sessions(true);
        admit(staff, "Mod", null);
        PlayerConnection connection = PlayerConnection.of(new Object());
        sessions.handlePlayerJoin(staff, "Mod", connection).join();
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
        admit(player, "Alex", null);
        sessions.handlePlayerJoin(player, "Alex", first).join();
        admit(player, "Alex", null);
        sessions.handlePlayerJoin(player, "Alex", second).join();
        CachedProfile live = registry.getProfile(player);
        moderation.freeze(player, staff);

        sessions.handlePlayerDisconnect(player, "Alex", first);

        assertSame(live, registry.getProfile(player));
        assertTrue(moderation.isFrozen(player));
        assertTrue(client.disconnects.isEmpty());
        assertFalse(platform.staffBroadcasts().contains(FROZEN_LEFT));

        sessions.handlePlayerDisconnect(player, "Alex", second);

        assertNull(registry.getProfile(player));
        assertEquals(Collections.singletonList(player + "@" + SESSION_STARTED_AT), client.disconnects);
        assertTrue(platform.staffBroadcasts().contains(FROZEN_LEFT));
    }

    @Test
    void aFrozenPlayerWhoLeavesAndRejoinsIsStillFrozen() {
        PlayerSessionService sessions = sessions(false);
        PlayerConnection first = PlayerConnection.of(new Object());
        admit(player, "Alex", null);
        sessions.handlePlayerJoin(player, "Alex", first).join();
        moderation.freeze(player, staff);

        sessions.handlePlayerDisconnect(player, "Alex", first);
        admit(player, "Alex", null);
        sessions.handlePlayerJoin(player, "Alex", PlayerConnection.of(new Object())).join();

        assertTrue(platform.staffBroadcasts().contains(FROZEN_LEFT));
        assertTrue(moderation.isFrozen(player));
        assertEquals(staff, moderation.snapshot().getState().getFrozen().get(player).getStaff());
    }

    private void screening(boolean noticed) {
        screeningNotice.apply(LiveSettingsSummary.newBuilder().setScreeningNotice(noticed).build());
    }

    private long screeningNoticesTo(UUID recipient) {
        return platform.sentTexts().stream()
                .filter(sent -> recipient.equals(sent.uuid()) && SCREENED.equals(sent.text().plainText()))
                .count();
    }

    private PlayerLoginRequest admit(UUID uuid, String name, @Nullable SimplePunishment mute) {
        PlayerLoginRequest request = new PlayerLoginRequest(uuid.toString(), name, "203.0.113.7", null, "hub");
        List<SimplePunishment> punishments = mute == null
                ? Collections.<SimplePunishment>emptyList() : Collections.singletonList(mute);
        admissions.admit(uuid, new Admission(request, new ActivePunishments(punishments), 0L, appealCodes));
        return request;
    }

    private PlayerSessionService sessions(boolean twoFactor) {
        cache.cacheStaffPermissions(staff, "Mod", "staff-1", "Moderator", null, new ArrayList<>());
        Staff2faService staff2fa = new Staff2faService(registry, new Staff2faConfig(twoFactor));
        services = new PluginServices(cache, locale, staff2fa, TestPluginServices.runningGate(cache, locale), null,
                chatInput, null, null, new PunishmentTypeCacheManager(), PanelUrl.of("https://panel.example.com"), null,
                new ConfigurationReload(Runnable::run, locale, () -> { }, () -> { }), TestPluginServices.EVIDENCE,
                new VoiceCaptureLimiter(System::currentTimeMillis));
        PluginServices.install(services);
        LoginMessages messages = new LoginMessages(locale);
        recorder = SessionRecorder.builder()
                .platform(platform)
                .httpClientHolder(TestHttpClients.connected(client))
                .registry(registry)
                .syncService(syncService)
                .messages(messages)
                .punishmentMessages(new PunishmentMessageService(locale, PanelUrl.of("https://panel.example.com")))
                .liveRules(liveRules)
                .retries(retries)
                .logger(new RecordingPluginLogger())
                .build();
        return PlayerSessionService.builder()
                .platform(platform)
                .cache(cache)
                .localeManager(locale)
                .staff2faService(staff2fa)
                .syncService(syncService)
                .httpClientHolder(TestHttpClients.connected(client))
                .moderation(moderation)
                .registry(registry)
                .verifiedStaff(services)
                .admissions(admissions)
                .loginSkins(new LoginSkins(uuid -> new CompletableFuture<WebPlayer>()))
                .messages(messages)
                .recorder(recorder)
                .chatInput(chatInput)
                .replays(() -> replayService)
                .liveRules(liveRules)
                .screeningNotice(screeningNotice)
                .build();
    }

    private static SimplePunishment mute() {
        return new SimplePunishment("MUTE", "MUTE", null, "Spam", "mute-1", null, null, null, true, 1, false, true, false);
    }

    private static CompletableFuture<PlayerJoinResponse> joined() {
        return CompletableFuture.completedFuture(
                new PlayerJoinResponse(ActivePunishments.none(), noNotifications(), SESSION_STARTED_AT, null));
    }

    private static List<SyncResponse.PlayerNotification> noNotifications() {
        return Collections.emptyList();
    }

    private static SyncResponse.PlayerNotification notification(String id) {
        return new SyncResponse.PlayerNotification(id, "Staff replied to your ticket", PlayerNotificationType.TICKET_REPLY, null, null, null, null, null);
    }

    private static final class RecordingClient extends FakeModlHttpClient {
        private final List<PlayerLoginRequest> joins = new CopyOnWriteArrayList<>();
        private final BlockingQueue<CompletableFuture<PlayerJoinResponse>> responses = new LinkedBlockingQueue<>();
        private final List<String> disconnects = new CopyOnWriteArrayList<>();
        private final List<String> staffDisconnects = new CopyOnWriteArrayList<>();

        private void respondWith(CompletableFuture<PlayerJoinResponse> response) {
            responses.add(response);
        }

        @Override
        public CompletableFuture<PlayerJoinResponse> playerJoin(PlayerLoginRequest request) {
            joins.add(request);
            CompletableFuture<PlayerJoinResponse> response = responses.poll();
            return response == null ? joined() : response;
        }

        @Override
        public CompletableFuture<Void> playerDisconnect(PlayerDisconnectRequest request) {
            disconnects.add(request.getMinecraftUuid() + "@" + request.getSessionStartedAt());
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> reportStaffDisconnect(String minecraftUuid) {
            staffDisconnects.add(minecraftUuid);
            return CompletableFuture.completedFuture(null);
        }
    }
}
