package gg.modl.minecraft.core.session;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.PlayerJoinResponse;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.login.LoginMessages;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.util.Java8Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class SessionRecorderTest {
    private final UUID player = UUID.randomUUID();
    private final PlayerConnection connection = PlayerConnection.of(new Object());
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final ManualScheduledExecutor retries = new ManualScheduledExecutor();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);
    private RuntimeException failure = new IllegalStateException("connection reset");
    private int joins;
    private final SessionRecorder recorder = SessionRecorder.builder()
            .platform(new FakePlatform().register(new AbstractPlayer(player, "Alex", true)))
            .httpClientHolder(TestHttpClients.connected(new FakeModlHttpClient() {
                @Override
                public CompletableFuture<PlayerJoinResponse> playerJoin(PlayerLoginRequest request) {
                    joins++;
                    return Java8Collections.failedFuture(new CompletionException(failure));
                }
            }))
            .registry(registry)
            .syncService(mock(SyncService.class))
            .messages(new LoginMessages(locale))
            .punishmentMessages(new PunishmentMessageService(locale, PanelUrl.of("https://panel.example.com")))
            .liveRules(new LiveChatRules())
            .retries(retries)
            .logger(logger)
            .build();

    @ParameterizedTest
    @ValueSource(ints = {401, 408, 409, 429})
    void aRefusalThatPassesIsRetried(int status) {
        failure = new ApiClientException(status, "later");

        recordJoin();
        retries.advance(SessionRecorder.FIRST_RETRY_MILLIS);

        assertEquals(2, joins);
        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void anUnavailablePanelIsRetried() {
        failure = new PanelUnavailableException("/players/join", 503, "moving");

        recordJoin();
        retries.advance(SessionRecorder.FIRST_RETRY_MILLIS);

        assertEquals(2, joins);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 403, 404})
    void aFinalRefusalEndsTheRetriesAndIsReported(int status) {
        failure = new ApiClientException(status, "refused");

        recordJoin();

        assertEquals(1, joins);
        assertEquals(0, retries.queued());
        assertEquals(1, logger.warnings().size());
    }

    @Test
    void theDelayDoublesUpToItsLimitAndEachWaitIsBetweenHalfAndTheFullDelay() {
        recordJoin();
        long delay = SessionRecorder.FIRST_RETRY_MILLIS;
        for (int attempt = 1; attempt <= 8; attempt++) {
            retries.advance(delay / 2 - 1);
            assertEquals(attempt, joins, "before half of " + delay);
            long waited = delay / 2 - 1;
            while (joins == attempt && waited < delay) {
                retries.advance(1);
                waited++;
            }
            assertEquals(attempt + 1, joins, "after " + delay);
            delay = Math.min(delay * 2, SessionRecorder.LONGEST_RETRY_MILLIS);
        }
        assertEquals(SessionRecorder.LONGEST_RETRY_MILLIS, delay);
    }

    @Test
    void aPlayerWhoLeftEndsTheRetries() {
        recordJoin();
        registry.destroyProfile(player, connection);

        retries.advance(SessionRecorder.FIRST_RETRY_MILLIS);

        assertEquals(1, joins);
        assertEquals(0, retries.queued());
    }

    private void recordJoin() {
        CachedProfile profile = registry.createProfile(player, connection);
        recorder.recordJoin(new SessionRecorder.Joining(player, "Alex", connection, profile,
                new PlayerLoginRequest(player.toString(), "Alex", "203.0.113.7", null, "hub"), profile.mutes().snapshot(),
                Collections.<WaitingAppealCode>emptyList())).join();
    }
}
