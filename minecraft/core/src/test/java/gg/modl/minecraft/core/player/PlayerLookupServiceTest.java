package gg.modl.minecraft.core.player;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerLookupServiceTest {
    private static final Executor INLINE = Runnable::run;

    @Test
    void anInvalidNameIsNotFoundWithoutAnyRequest() {
        List<String> lookedUp = new ArrayList<>();
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(recording(lookedUp)), INLINE, false);

        assertEquals(Optional.empty(), lookup.lookupAccount("Steve&queryMojang=false").join());
        assertEquals(Optional.empty(), lookup.lookupPlayer("X#").join());
        assertEquals(Optional.empty(), lookup.lookupAccount("two words").join());

        assertEquals(Collections.emptyList(), lookedUp);
    }

    @Test
    void aValidNameIsLookedUp() {
        List<String> lookedUp = new ArrayList<>();
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(recording(lookedUp)), INLINE, false);

        assertEquals(Optional.empty(), lookup.lookupAccount("Steve").join());
        assertEquals(Optional.empty(), lookup.lookupPlayer(".BedrockSteve").join());

        assertEquals(Arrays.asList("Steve", ".BedrockSteve"), lookedUp);
    }

    @Test
    void anOnlinePlayerIsFoundWithoutAnyRequest() {
        List<String> lookedUp = new ArrayList<>();
        AbstractPlayer steve = new AbstractPlayer(UUID.randomUUID(), "Steve", true);
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform().register(steve),
                TestHttpClients.connected(recording(lookedUp)), INLINE, true);

        CompletableFuture<Optional<AbstractPlayer>> found = lookup.lookupPlayer("Steve");

        assertTrue(found.isDone());
        assertSame(steve, found.join().orElse(null));
        assertEquals(Collections.emptyList(), lookedUp);
    }

    @Test
    void aKnownAccountBecomesAnOfflinePlayer() {
        UUID uuid = UUID.randomUUID();
        Account account = new Account(null, uuid, Collections.emptyList(), null, null, null, null, null);
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(answering(new PlayerNameResponse(null, account, 200))), INLINE, false);

        AbstractPlayer player = lookup.lookupPlayer("Steve").join().orElse(null);

        assertEquals(uuid, player == null ? null : player.getUuid());
        assertEquals("Steve", player == null ? null : player.getUsername());
        assertSame(account, lookup.lookupAccount("Steve").join().orElse(null));
    }

    @Test
    void aLookupTheBackendHasNotAnsweredLeavesTheCallerFree() {
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(answering(new CompletableFuture<>())), INLINE, true);

        assertFalse(lookup.lookupPlayer("Steve").isDone());
        assertFalse(lookup.lookupAccount("Steve").isDone());
    }

    @Test
    void aFailedBackendLookupFailsTheLookup() {
        PanelUnavailableException unavailable = new PanelUnavailableException("/v3", 503, "unavailable");
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(failing(unavailable)), INLINE, false);

        CompletionException account = assertThrows(CompletionException.class, () -> lookup.lookupAccount("Steve").join());
        CompletionException player = assertThrows(CompletionException.class, () -> lookup.lookupPlayer("Steve").join());

        assertSame(unavailable, account.getCause());
        assertSame(unavailable, player.getCause());
    }

    @Test
    void theBackendLookupCarriesTheOwnersMojangChoice() {
        List<Boolean> choices = new ArrayList<>();
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                choices.add(request.isQueryMojang());
                return CompletableFuture.completedFuture(new PlayerNameResponse(null, null, 404));
            }
        };

        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, false).lookupAccount("Steve").join();
        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, false).lookupPlayer("Steve").join();
        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, true).lookupAccount("Steve").join();
        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, true).lookupPlayer("Steve").join();

        assertEquals(Arrays.asList(false, false, true, true), choices);
    }

    @Test
    void aNameTheBackendDoesNotKnowIsNotLookedUpOnTheServer() {
        FakePlatform platform = new FakePlatform().registerKnownProfile(new AbstractPlayer(UUID.randomUUID(), "Steve", false));
        PlayerLookupService lookup = new PlayerLookupService(platform,
                TestHttpClients.connected(failing(new ApiClientException(404, "Player not found", "NOT_FOUND"))), INLINE, true);

        assertEquals(Optional.empty(), lookup.lookupPlayer("Steve").join());
    }

    @Test
    void anUnansweredLookupAsksTheServerOffTheCallerWhateverTheMojangChoice() {
        AbstractPlayer known = new AbstractPlayer(UUID.randomUUID(), "Steve", false);
        FakeModlHttpClient unreachable = failing(new PanelUnavailableException("/v3", 503, "unavailable"));
        List<Runnable> queued = new ArrayList<>();

        CompletableFuture<Optional<AbstractPlayer>> allowed = new PlayerLookupService(new FakePlatform().registerKnownProfile(known),
                TestHttpClients.connected(unreachable), queued::add, true).lookupPlayer("Steve");
        CompletableFuture<Optional<AbstractPlayer>> refused = new PlayerLookupService(new FakePlatform().registerKnownProfile(known),
                TestHttpClients.connected(unreachable), queued::add, false).lookupPlayer("Steve");

        assertFalse(allowed.isDone());
        assertFalse(refused.isDone());
        assertEquals(2, queued.size());
        queued.forEach(Runnable::run);

        assertSame(known, allowed.join().orElse(null));
        assertSame(known, refused.join().orElse(null));
    }

    @Test
    void anOfflineModeServerAnswersWithTheUuidThePlayerHasThere() {
        UUID offlineUuid = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(StandardCharsets.UTF_8));
        FakePlatform offlineMode = new FakePlatform().registerKnownProfile(new AbstractPlayer(offlineUuid, "Steve", false));
        PlayerLookupService lookup = new PlayerLookupService(offlineMode,
                TestHttpClients.connected(failing(new PanelUnavailableException("/v3", 503, "unavailable"))), INLINE, true);

        AbstractPlayer player = lookup.lookupPlayer("Steve").join().orElse(null);

        assertEquals(offlineUuid, player == null ? null : player.getUuid());
        assertEquals("Steve", player == null ? null : player.getUsername());
        assertFalse(player == null || player.isOnline());
    }

    @Test
    void anUnansweredLookupWithoutAKnownProfileFailsWithTheBackendFailure() {
        PanelUnavailableException unavailable = new PanelUnavailableException("/v3", 503, "unavailable");
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(failing(unavailable)), INLINE, true);

        CompletionException failure = assertThrows(CompletionException.class, () -> lookup.lookupPlayer("Steve").join());

        assertSame(unavailable, failure.getCause());
    }

    @Test
    void aSaturatedExecutorFailsTheUnansweredLookup() {
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(failing(new PanelUnavailableException("/v3", 503, "unavailable"))),
                command -> {
                    throw new RejectedExecutionException("full");
                }, true);

        CompletionException failure = assertThrows(CompletionException.class, () -> lookup.lookupPlayer("Steve").join());

        assertTrue(failure.getCause() instanceof RejectedExecutionException);
    }

    private static FakeModlHttpClient answering(PlayerNameResponse response) {
        return answering(CompletableFuture.completedFuture(response));
    }

    private static FakeModlHttpClient answering(CompletableFuture<PlayerNameResponse> response) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                return response;
            }
        };
    }

    private static FakeModlHttpClient failing(RuntimeException failure) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                CompletableFuture<PlayerNameResponse> future = new CompletableFuture<>();
                future.completeExceptionally(failure);
                return future;
            }
        };
    }

    private static FakeModlHttpClient recording(List<String> lookedUp) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
                lookedUp.add(request.getMinecraftUsername());
                return CompletableFuture.completedFuture(new PlayerNameResponse(null, null, 404));
            }
        };
    }
}
