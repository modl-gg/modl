package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.LinkedAccountsResponse;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AltsCommandTest {
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174501");
    private static final String EMPTY = "No linked accounts found.";

    @Test
    void aFailedLinkedAccountsRequestReportsTheFailureInsteadOfNoAlts() {
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("print.alts.header", "Alts of {player}")
                .put("print.alts.empty", EMPTY)
                .put("print.alts.footer", "End")
                .put("player_lookup.error", "Lookup failed: {error}");
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerLookupResponse(null, target(), 200));
            }

            @Override
            public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid, int page, int limit) {
                CompletableFuture<LinkedAccountsResponse> failed = new CompletableFuture<>();
                failed.completeExceptionally(new ApiClientException(500, "server error", "INTERNAL"));
                return failed;
            }
        };
        AltsCommand command = new AltsCommand(TestHttpClients.connected(client), new FakePlatform(),
                new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), localeManager);
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");

        command.alts(actor, "Target", "-p");

        assertFalse(actor.messages().contains(EMPTY));
        assertEquals("Lookup failed: server error", actor.lastMessage());
    }

    @Test
    void offlineAltsArePrintedWithTheStandingFromTheLinkedAccountsResponse() {
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("print.alts.entry", "{ordinal}. {username} ({status})")
                .put("print.alts.status_banned", "Banned")
                .put("print.alts.status_muted", "Muted")
                .put("print.alts.status_banned_and_muted", "Banned & Muted")
                .put("print.alts.status_clean", "Clean")
                .withFallback(path -> path);
        List<Account> alts = Arrays.asList(
                TestAccounts.account(UUID.randomUUID(), "BannedAlt",
                        Collections.singletonList(TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_BAN))),
                TestAccounts.account(UUID.randomUUID(), "MutedAlt",
                        Collections.singletonList(TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_MUTE))),
                TestAccounts.account(UUID.randomUUID(), "BothAlt", Arrays.asList(
                        TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_BAN),
                        TestAccounts.activePunishment(PunishmentTypeClassifier.ORDINAL_MUTE))),
                TestAccounts.account(UUID.randomUUID(), "CleanAlt", Collections.emptyList()));
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerLookupResponse(null, target(), 200));
            }

            @Override
            public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid, int page, int limit) {
                return CompletableFuture.completedFuture(new LinkedAccountsResponse(alts, 200, -1, -1, false, false));
            }
        };
        AltsCommand command = new AltsCommand(TestHttpClients.connected(client), new FakePlatform(),
                new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), localeManager);
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");

        command.alts(actor, "Target", "-p");

        assertTrue(actor.messages().contains("1. BannedAlt (Banned)"));
        assertTrue(actor.messages().contains("2. MutedAlt (Muted)"));
        assertTrue(actor.messages().contains("3. BothAlt (Banned & Muted)"));
        assertTrue(actor.messages().contains("4. CleanAlt (Clean)"));
    }

    @Test
    void aPageIsAskedFromTheServerAndCountsOnFromTheEarlierPages() {
        PagedAccounts client = new PagedAccounts(19);

        FakeCommandActor actor = printAlts(client, "-p 2");

        assertEquals(Collections.singletonList("2/8"), client.requests);
        assertEquals(Arrays.asList("print.alts.header", "9. Alt9", "10. Alt10", "11. Alt11", "12. Alt12", "13. Alt13",
                "14. Alt14", "15. Alt15", "16. Alt16", "2/3 of 19", "print.alts.footer"), actor.messages());
    }

    @Test
    void aPagePastTheEndShowsTheLastPage() {
        PagedAccounts client = new PagedAccounts(9);

        FakeCommandActor actor = printAlts(client, "-p 7");

        assertEquals(Arrays.asList("7/8", "2/8"), client.requests);
        assertEquals(Arrays.asList("print.alts.header", "9. Alt9", "2/2 of 9", "print.alts.footer"), actor.messages());
    }

    @Test
    void aPlayerWithoutLinkedAccountsIsAskedForOnce() {
        PagedAccounts client = new PagedAccounts(0);

        FakeCommandActor actor = printAlts(client, "-p 3");

        assertEquals(Collections.singletonList("3/8"), client.requests);
        assertEquals(Arrays.asList("print.alts.header", "print.alts.empty", "print.alts.footer"), actor.messages());
    }

    private static FakeCommandActor printAlts(FakeModlHttpClient client, String flags) {
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("print.alts.entry", "{ordinal}. {username}")
                .put("print.alts.total", "{page}/{total_pages} of {count}")
                .withFallback(path -> path);
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        new AltsCommand(TestHttpClients.connected(client), new FakePlatform(),
                new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), localeManager).alts(actor, "Target", flags);
        return actor;
    }

    private static final class PagedAccounts extends FakeModlHttpClient {
        private final int total;
        private final List<String> requests = new ArrayList<>();

        PagedAccounts(int total) {
            this.total = total;
        }

        @Override
        public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
            return CompletableFuture.completedFuture(new PlayerLookupResponse(null, target(), 200));
        }

        @Override
        public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid, int page, int limit) {
            requests.add(page + "/" + limit);
            List<Account> accounts = new ArrayList<>();
            for (int number = (page - 1) * limit + 1; number <= Math.min(total, page * limit); number++) {
                accounts.add(TestAccounts.account(UUID.randomUUID(), "Alt" + number));
            }
            return CompletableFuture.completedFuture(
                    new LinkedAccountsResponse(accounts, 200, total, page, page * limit < total, false));
        }
    }

    private static PlayerLookupResponse.PlayerData target() {
        return new PlayerLookupResponse.PlayerData(TARGET.toString(), "Target", null, null, null, null, false);
    }
}
