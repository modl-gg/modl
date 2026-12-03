package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.LinkedAccountsResponse;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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
            public CompletableFuture<LinkedAccountsResponse> getLinkedAccounts(UUID uuid) {
                CompletableFuture<LinkedAccountsResponse> failed = new CompletableFuture<>();
                failed.completeExceptionally(new ApiClientException(500, "server error", "INTERNAL"));
                return failed;
            }
        };
        AltsCommand command = new AltsCommand(TestHttpClients.connected(client), new FakePlatform(),
                new Cache(new CachedProfileRegistry()), localeManager);
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");

        command.alts(actor, "Target", "-p");

        assertFalse(actor.messages().contains(EMPTY));
        assertEquals("Lookup failed: server error", actor.lastMessage());
    }

    private static PlayerLookupResponse.PlayerData target() {
        return new PlayerLookupResponse.PlayerData(TARGET.toString(), "Target", null, null, null, null, null,
                null, null, null, null, null, false);
    }
}
