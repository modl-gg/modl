package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.ActivePunishments;
import gg.modl.minecraft.api.http.response.LoginCheckResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.service.sync.SyncService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoginCheckTest {
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final LoginAttempt ATTEMPT = new LoginAttempt(PLAYER, "modltester", "203.0.113.7", null);
    private static final String BANNED = "you are banned", UNVERIFIABLE = "could not be checked",
            INVALID_NAME = "invalid name", STAT_WIPE = "relog for the stat wipe", CONNECTION_FAILED = "connection failed";

    private final Admissions admissions = new Admissions();
    private final SyncService syncService = mock(SyncService.class);
    private final PunishmentMessageService punishmentMessages = mock(PunishmentMessageService.class);
    private final RecordingClient client = new RecordingClient();
    private final MapLocaleManager locale = new MapLocaleManager()
            .put("api_errors.ban_check_failed", UNVERIFIABLE)
            .put("api_errors.connection_failed", CONNECTION_FAILED)
            .put("api_errors.invalid_name", INVALID_NAME)
            .put("stat_wipe.kick_message", STAT_WIPE);

    @Test
    void aPlayerWithoutABanIsAdmittedWithTheCheckedRequestAndPunishments() {
        SimplePunishment mute = punishment("MUTE");
        client.answer(new LoginCheckResponse(new ActivePunishments(Collections.singletonList(mute)),
                Collections.<SyncResponse.PendingStatWipe>emptyList(), null));

        LoginVerdict verdict = check(TestHttpClients.connected(client)).check(ATTEMPT).join();

        assertTrue(verdict.isAdmitted());
        Admission admission = admissions.take(PLAYER);
        assertNotNull(admission);
        assertEquals(client.requests.get(0), admission.getRequest());
        assertEquals("hub", admission.getRequest().getServerName());
        assertEquals(Collections.singletonList(mute), admission.getPunishments().mutes());
    }

    @Test
    void theAdmissionCarriesTheFirstSeenTimeOnlyWhenThePanelNamesOne() {
        client.answer(new LoginCheckResponse(ActivePunishments.none(),
                Collections.<SyncResponse.PendingStatWipe>emptyList(), 1_700_000_000_000L));
        check(TestHttpClients.connected(client)).check(ATTEMPT).join();
        Admission known = admissions.take(PLAYER);
        assertNotNull(known);
        assertEquals(Long.valueOf(1_700_000_000_000L), known.getFirstSeenAt());

        client.answer(new LoginCheckResponse(ActivePunishments.none(), Collections.<SyncResponse.PendingStatWipe>emptyList(), null));
        check(TestHttpClients.connected(client)).check(ATTEMPT).join();
        Admission unknown = admissions.take(PLAYER);
        assertNotNull(unknown);
        assertNull(unknown.getFirstSeenAt());
    }

    @Test
    void aBannedPlayerIsRefusedWithTheBanMessageAndNotAdmitted() {
        SimplePunishment ban = punishment("BAN");
        when(punishmentMessages.formatBanMessage(ban, PunishmentMessageContext.LOGIN)).thenReturn(ChatText.literal(BANNED));
        client.answer(new LoginCheckResponse(new ActivePunishments(Collections.singletonList(ban)),
                Collections.<SyncResponse.PendingStatWipe>emptyList(), null));

        LoginVerdict verdict = check(TestHttpClients.connected(client)).check(ATTEMPT).join();

        assertFalse(verdict.isAdmitted());
        assertEquals(BANNED, verdict.refusalText().legacyText());
        assertNull(admissions.take(PLAYER));
    }

    @Test
    void aStartedStatWipeRefusesTheLoginSoThePlayerRejoinsWiped() {
        List<SyncResponse.PendingStatWipe> wipes =
                Collections.singletonList(new SyncResponse.PendingStatWipe(PLAYER.toString(), "modltester", "wipe-1"));
        when(syncService.startStatWipesAtLogin(anyCollection())).thenReturn(true);
        client.answer(new LoginCheckResponse(ActivePunishments.none(), wipes, null));

        LoginVerdict verdict = check(TestHttpClients.connected(client)).check(ATTEMPT).join();

        assertEquals(STAT_WIPE, verdict.refusalText().legacyText());
        assertNull(admissions.take(PLAYER));
    }

    @Test
    void aNameOutsideThePlayerNameRuleIsRefusedWithoutAsking() {
        LoginVerdict verdict = check(TestHttpClients.connected(client))
                .check(new LoginAttempt(PLAYER, "Some Name!", "203.0.113.7", null)).join();

        assertEquals(INVALID_NAME, verdict.refusalText().legacyText());
        assertTrue(client.requests.isEmpty());
    }

    @Test
    void aFailedCheckRefusesAndForgetsAnEarlierAdmission() {
        admissions.admit(PLAYER, new Admission(
                new PlayerLoginRequest(PLAYER.toString(), "modltester", "203.0.113.7", null, "hub"), ActivePunishments.none(), 0L));
        CompletableFuture<LoginCheckResponse> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("the panel answered 500"));
        client.answers.add(failed);

        LoginVerdict verdict = check(TestHttpClients.connected(client)).check(ATTEMPT).join();

        assertEquals(UNVERIFIABLE, verdict.refusalText().legacyText());
        assertNull(admissions.take(PLAYER));
    }

    @Test
    void anUnreachablePanelRefusesWithTheConnectionMessage() {
        CompletableFuture<LoginCheckResponse> unreachable = new CompletableFuture<>();
        unreachable.completeExceptionally(new PanelUnavailableException("/v3/minecraft/players/login-check", 0,
                "V3 API unreachable: ConnectException - Connection refused"));
        client.answers.add(unreachable);

        LoginVerdict verdict = check(TestHttpClients.connected(client)).check(ATTEMPT).join();

        assertEquals(CONNECTION_FAILED, verdict.refusalText().legacyText());
    }

    @Test
    void aCheckWithoutABackendConnectionIsRefused() {
        LoginVerdict verdict = check(new HttpClientHolder()).check(ATTEMPT).join();

        assertEquals(UNVERIFIABLE, verdict.refusalText().legacyText());
    }

    private LoginCheck check(HttpClientHolder holder) {
        RecordingPluginLogger logger = new RecordingPluginLogger();
        return LoginCheck.builder()
                .httpClientHolder(holder)
                .admissions(admissions)
                .loginSkins(new LoginSkins(uuid -> new CompletableFuture<WebPlayer>()))
                .messages(new LoginMessages(locale))
                .punishmentMessages(punishmentMessages)
                .syncService(syncService)
                .forwardedAddressNotice(new ForwardedAddressNotice(logger))
                .invalidNameNotice(new InvalidNameNotice(logger))
                .serverName(() -> "hub")
                .logger(logger)
                .build();
    }

    private static SimplePunishment punishment(String category) {
        return new SimplePunishment(category, category, null, "Rule violation", category + "-1",
                null, null, null, true, 1, false, true, false);
    }

    private static final class RecordingClient extends FakeModlHttpClient {
        private final List<PlayerLoginRequest> requests = new CopyOnWriteArrayList<>();
        private final List<CompletableFuture<LoginCheckResponse>> answers = new CopyOnWriteArrayList<>();

        private void answer(LoginCheckResponse response) {
            answers.add(CompletableFuture.completedFuture(response));
        }

        @Override
        public CompletableFuture<LoginCheckResponse> loginCheck(PlayerLoginRequest request) {
            requests.add(request);
            return answers.remove(0);
        }
    }
}
