package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.LinkedAccountsResponse;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.staff.action.InspectActions;
import gg.modl.minecraft.core.staff.action.StaffActionContext;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.util.Java8Collections;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectCommandTest {
    private static final Instant ISSUED = Instant.ofEpochMilli(1_776_735_408_919L);
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174502");
    private static final String PUNISHMENT_ID = "QPGGDOOF";

    private final FakePlatform platform = new FakePlatform();

    @Test
    void anExpiredBanIsShownAsInactive() {
        PunishmentDetailResponse.PunishmentDetail expired = PunishmentDetailResponse.PunishmentDetail.builder()
                .issued(ISSUED)
                .active(false)
                .data(Collections.singletonMap("duration", (Object) 60_000L))
                .build();

        assertEquals("status_inactive", InspectCommand.detailStatusKey(expired));
    }

    @Test
    void aRunningBanIsShownAsActive() {
        PunishmentDetailResponse.PunishmentDetail running = PunishmentDetailResponse.PunishmentDetail.builder()
                .issued(ISSUED)
                .active(true)
                .build();

        assertEquals("status_active", InspectCommand.detailStatusKey(running));
    }

    @Test
    void aPardonAndARollbackWinOverTheActiveState() {
        PunishmentDetailResponse.PunishmentDetail pardoned = PunishmentDetailResponse.PunishmentDetail.builder()
                .active(false)
                .modifications(Collections.singletonList(new Modification(Modification.Type.MANUAL_PARDON, "Admin", ISSUED, null)))
                .build();
        PunishmentDetailResponse.PunishmentDetail rolledBack = PunishmentDetailResponse.PunishmentDetail.builder()
                .active(false)
                .modifications(Collections.singletonList(new Modification(Modification.Type.ROLLBACK, "Admin", ISSUED, null)))
                .build();

        assertEquals("status_pardoned", InspectCommand.detailStatusKey(pardoned));
        assertEquals("status_rolled_back", InspectCommand.detailStatusKey(rolledBack));
    }

    @Test
    void aBarePunishmentIdPrintsThatPunishment() {
        FakeCommandActor console = FakeCommandActor.console();
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return CompletableFuture.completedFuture(new PunishmentDetailResponse(
                        PunishmentDetailResponse.PunishmentDetail.builder().id(punishmentId).playerName("Target")
                                .issued(ISSUED).active(true).build(), 200));
            }
        };

        inspectCommand(client).inspect(console, PUNISHMENT_ID, null);

        assertTrue(console.messages().contains("Punishment " + PUNISHMENT_ID), console.messages().toString());
        assertTrue(console.messages().contains("Player: Target"), console.messages().toString());
        String issued = new LocaleManager().formatDate(ISSUED).plainText();
        assertNotEquals(ISSUED.toString(), issued);
        assertTrue(console.messages().contains("Date: " + issued), console.messages().toString());
    }

    @Test
    void aBareIdThatNamesNoPunishmentInspectsThePlayerOfThatName() {
        FakeCommandActor console = FakeCommandActor.console();
        FakeModlHttpClient client = new TargetLookups(PUNISHMENT_ID, Collections.emptyList()) {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return Java8Collections.failedFuture(new ApiClientException(404, "Punishment not found", "NOT_FOUND"));
            }
        };

        inspectCommand(client).inspect(console, PUNISHMENT_ID, null);

        assertTrue(console.messages().contains("Inspect " + PUNISHMENT_ID), console.messages().toString());
    }

    @Test
    void aHashPrefixedIdThatNamesNoPunishmentAnswersNotFoundWithoutAPlayerLookup() {
        FakeCommandActor console = FakeCommandActor.console();
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return Java8Collections.failedFuture(new ApiClientException(404, "Punishment not found", "NOT_FOUND"));
            }
        };

        inspectCommand(client).inspect(console, "#" + PUNISHMENT_ID, null);

        assertEquals(Collections.singletonList("Punishment #" + PUNISHMENT_ID + " not found."), console.messages());
    }

    @Test
    void aPlayerNameIsNeverLookedUpAsAPunishment() {
        FakeCommandActor console = FakeCommandActor.console();

        inspectCommand(new TargetLookups("Target", Collections.emptyList())).inspect(console, "Target", "-p");

        assertTrue(console.messages().contains("Inspect Target"), console.messages().toString());
    }

    @Test
    void offlineLinkedAccountsArePrintedWithTheStandingFromTheLinkedAccountsResponse() {
        List<Account> linked = Arrays.asList(
                TestAccounts.account(UUID.randomUUID(), "BannedAlt",
                        Collections.singletonList(TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_BAN))),
                TestAccounts.account(UUID.randomUUID(), "MutedAlt",
                        Collections.singletonList(TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_MUTE))),
                TestAccounts.account(UUID.randomUUID(), "BothAlt", Arrays.asList(
                        TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_BAN),
                        TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_MUTE))),
                TestAccounts.account(UUID.randomUUID(), "CleanAlt", Collections.emptyList()));
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");

        inspectCommand(new TargetLookups("Target", linked)).inspect(actor, "Target", "-p");

        assertTrue(actor.messages().contains("1. BannedAlt (banned)"));
        assertTrue(actor.messages().contains("2. MutedAlt (muted)"));
        assertTrue(actor.messages().contains("3. BothAlt (banned & muted)"));
        assertTrue(actor.messages().contains("4. CleanAlt (clean)"));
    }

    @Test
    void theFirstFiveLinkedAccountsAreAskedForAndTheRestIsCounted() {
        List<String> requests = new ArrayList<>();
        FakeModlHttpClient client = new TargetLookups("Target", Collections.emptyList()) {
            @Override
            public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid, int page, int limit) {
                requests.add(page + "/" + limit);
                List<Account> accounts = new ArrayList<>();
                for (int number = 1; number <= limit; number++) accounts.add(TestAccounts.account(UUID.randomUUID(), "Alt" + number));
                return CompletableFuture.completedFuture(new LinkedAccountsResponse(accounts, 200, 37, page, true, false));
            }
        };

        List<String> printed = printed(client);

        assertEquals(Collections.singletonList("1/5"), requests);
        assertTrue(printed.contains("5. Alt5 (clean)"), printed.toString());
        assertTrue(printed.contains("and 32 more"), printed.toString());
    }

    @Test
    void theNewestThreeNotesArePrinted() {
        List<Note> oldestFirst = new ArrayList<>();
        for (int day = 1; day <= 5; day++) {
            oldestFirst.add(new Note("note " + day, ISSUED.plusSeconds(day * 86_400L), "Admin", null));
        }

        List<String> printed = printed(withProfile(profile(oldestFirst, Collections.emptyList())));

        assertTrue(printed.containsAll(Arrays.asList("1. note 5", "2. note 4", "3. note 3")), printed.toString());
        assertFalse(printed.contains("4. note 2"), printed.toString());
    }

    @Test
    void theBannedStatusComesFromTheAccount() {
        List<String> printed = printed(withProfile(profile(Collections.emptyList(),
                Collections.singletonList(TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_BAN)))));

        assertTrue(printed.contains("Banned: general.answer_yes"), printed.toString());
    }

    @Test
    void sectionsThatCouldNotBeLoadedAreNotShownAsEmpty() {
        ApiClientException rateLimited = new ApiClientException(429, "Too many requests", "RATE_LIMITED");

        List<String> printed = printed(failingSections(rateLimited, rateLimited));

        assertEquals(2, Collections.frequency(printed, "print.inspect.unavailable"), printed.toString());
        assertFalse(printed.contains("print.inspect.no_notes"), printed.toString());
        assertFalse(printed.contains("print.inspect.no_linked_accounts"), printed.toString());
        assertEquals(Collections.emptyList(), platform.recordingLogger().warnings());
    }

    @Test
    void anUnexpectedFailureOfASectionIsLogged() {
        List<String> printed = printed(failingSections(new IllegalStateException("broken profile"),
                new ApiClientException(404, "Player not found", "NOT_FOUND")));

        assertEquals(1, Collections.frequency(printed, "print.inspect.unavailable"), printed.toString());
        assertTrue(printed.contains("print.inspect.no_linked_accounts"), printed.toString());
        assertEquals(1, platform.recordingLogger().warnings().size(), platform.recordingLogger().warnings().toString());
    }

    @Test
    void anUnsuccessfulProfileAnswerIsNotAPlayerWithoutNotes() {
        List<String> printed = printed(withProfile(new PlayerProfileResponse(TestAccounts.account(TARGET, "Target"), 500, -1, -1)));

        assertTrue(printed.contains("print.inspect.unavailable"), printed.toString());
        assertFalse(printed.contains("print.inspect.no_notes"), printed.toString());
    }

    @Test
    void aPlayerTheServerDoesNotKnowHasNoNotesAndNoLinkedAccounts() {
        ApiClientException unknown = new ApiClientException(404, "Player not found", "NOT_FOUND");

        List<String> printed = printed(failingSections(unknown, unknown));

        assertTrue(printed.contains("print.inspect.no_notes"), printed.toString());
        assertTrue(printed.contains("print.inspect.no_linked_accounts"), printed.toString());
    }

    @Test
    void aTicketListAsLongAsItsLimitIsOnlyALowerBound() {
        assertTrue(printed(withTickets(499)).contains("Tickets: 499"));
        assertTrue(printed(withTickets(500)).contains("Tickets: 500 or more"));
    }

    private List<String> printed(FakeModlHttpClient client) {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        inspectCommand(client).inspect(actor, "Target", "-p");
        return actor.messages().stream().map(line -> line.replaceAll("§.", "")).collect(Collectors.toList());
    }

    private static PlayerProfileResponse profile(List<Note> notes, List<Punishment> punishments) {
        return new PlayerProfileResponse(new Account("player-1", TARGET,
                Collections.singletonList(TestAccounts.username("Target")), notes, Collections.emptyList(), punishments,
                Collections.emptyMap()), 200, -1, -1);
    }

    private static FakeModlHttpClient withProfile(PlayerProfileResponse profile) {
        return new TargetLookups("Target", Collections.emptyList()) {
            @Override
            public CompletableFuture<PlayerProfileResponse> lookupPlayerProfile(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(profile);
            }
        };
    }

    private static FakeModlHttpClient failingSections(Exception profileFailure, Exception linkedFailure) {
        return new TargetLookups("Target", Collections.emptyList()) {
            @Override
            public CompletableFuture<PlayerProfileResponse> lookupPlayerProfile(PlayerLookupRequest request) {
                return Java8Collections.failedFuture(profileFailure);
            }

            @Override
            public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid, int page, int limit) {
                return Java8Collections.failedFuture(linkedFailure);
            }
        };
    }

    private static FakeModlHttpClient withTickets(int count) {
        List<PlayerLookupResponse.RecentTicket> tickets = Collections.nCopies(count,
                new PlayerLookupResponse.RecentTicket("1", "Title", "support", "Open", null, null));
        return new TargetLookups("Target", Collections.emptyList()) {
            @Override
            public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerLookupResponse(null, new PlayerLookupResponse.PlayerData(
                        TARGET.toString(), "Target", null, null, null, tickets, false), 200));
            }
        };
    }

    private InspectCommand inspectCommand(FakeModlHttpClient client) {
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("print.inspect.header", "Inspect {player}")
                .put("print.inspect.linked_account_entry", "{ordinal}. {username} ({status})")
                .put("print.inspect.linked_account_more", "and {count} more")
                .put("print.inspect.note_entry", "{ordinal}. {text}")
                .put("print.inspect.currently_banned", "Banned: {status}")
                .put("print.inspect.total_tickets", "Tickets: {count}")
                .put("print.inspect.total_tickets_capped", "Tickets: {count} or more")
                .put("player_lookup.status.banned", "banned")
                .put("player_lookup.status.muted", "muted")
                .put("player_lookup.status.banned_and_muted", "banned & muted")
                .put("player_lookup.status.no_punishments", "clean")
                .put("print.punishment_detail.header", "Punishment {id}")
                .put("print.punishment_detail.player", "Player: {player}")
                .put("print.punishment_detail.date", "Date: {date}")
                .put("print.punishment_detail.not_found", "Punishment #{id} not found.")
                .withFallback(path -> path);
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        HttpClientHolder httpClient = TestHttpClients.connected(client);
        return new InspectCommand(httpClient, platform, cache, localeManager, PanelUrl.of("https://panel.example.com"),
                new PunishmentTypeCacheManager(), new InspectActions(
                        new StaffActionContext(platform, cache, localeManager, new ModerationSessionService()), httpClient));
    }

    private static class TargetLookups extends FakeModlHttpClient {
        private final String name;
        private final List<Account> linked;

        TargetLookups(String name, List<Account> linked) {
            this.name = name;
            this.linked = linked;
        }

        @Override
        public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
            return CompletableFuture.completedFuture(new PlayerLookupResponse(null, new PlayerLookupResponse.PlayerData(
                    TARGET.toString(), name, null, null, null, null, false), 200));
        }

        @Override
        public CompletableFuture<PlayerProfileResponse> lookupPlayerProfile(PlayerLookupRequest request) {
            return CompletableFuture.completedFuture(TestAccounts.profileResponse(TARGET, name));
        }

        @Override
        public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid, int page, int limit) {
            return CompletableFuture.completedFuture(new LinkedAccountsResponse(linked, 200, -1, -1, false, false));
        }
    }
}
