package gg.modl.minecraft.core.player;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Function;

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
                TestHttpClients.connected(recording(lookedUp)), INLINE, PlayerLookupServiceTest::noMojangLookup, false);

        assertEquals(Optional.empty(), lookup.lookupAccount("Steve&queryMojang=false").join());
        assertEquals(Optional.empty(), lookup.lookupPlayer("X#").join());
        assertEquals(Optional.empty(), lookup.lookupAccount("two words").join());

        assertEquals(Collections.emptyList(), lookedUp);
    }

    @Test
    void aValidNameIsLookedUp() {
        List<String> lookedUp = new ArrayList<>();
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(recording(lookedUp)), INLINE, PlayerLookupServiceTest::noMojangLookup, false);

        assertEquals(Optional.empty(), lookup.lookupAccount("Steve").join());
        assertEquals(Optional.empty(), lookup.lookupPlayer(".BedrockSteve").join());

        assertEquals(Arrays.asList("Steve", ".BedrockSteve"), lookedUp);
    }

    @Test
    void anOnlinePlayerIsFoundWithoutAnyRequest() {
        List<String> lookedUp = new ArrayList<>();
        AbstractPlayer steve = new AbstractPlayer(UUID.randomUUID(), "Steve", true);
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform().register(steve),
                TestHttpClients.connected(recording(lookedUp)), INLINE, PlayerLookupServiceTest::noMojangLookup, true);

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
                TestHttpClients.connected(answering(new PlayerNameResponse(null, account, 200))), INLINE, PlayerLookupServiceTest::noMojangLookup, false);

        AbstractPlayer player = lookup.lookupPlayer("Steve").join().orElse(null);

        assertEquals(uuid, player == null ? null : player.getUuid());
        assertEquals("Steve", player == null ? null : player.getUsername());
        assertSame(account, lookup.lookupAccount("Steve").join().orElse(null));
    }

    @Test
    void aLookupTheBackendHasNotAnsweredLeavesTheCallerFree() {
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(answering(new CompletableFuture<>())), INLINE, PlayerLookupServiceTest::noMojangLookup, true);

        assertFalse(lookup.lookupPlayer("Steve").isDone());
        assertFalse(lookup.lookupAccount("Steve").isDone());
    }

    @Test
    void aFailedBackendLookupFailsTheLookup() {
        PanelUnavailableException unavailable = new PanelUnavailableException("/v3", 503, "unavailable");
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(failing(unavailable)), INLINE, PlayerLookupServiceTest::noMojangLookup, false);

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

        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, PlayerLookupServiceTest::noMojangLookup, false).lookupAccount("Steve").join();
        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, PlayerLookupServiceTest::noMojangLookup, false).lookupPlayer("Steve").join();
        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, PlayerLookupServiceTest::noMojangLookup, true).lookupAccount("Steve").join();
        new PlayerLookupService(new FakePlatform(), TestHttpClients.connected(client), INLINE, PlayerLookupServiceTest::noMojangLookup, true).lookupPlayer("Steve").join();

        assertEquals(Arrays.asList(false, false, true, true), choices);
    }

    @Test
    void aNameTheBackendDoesNotKnowIsNotAskedAtMojangAgain() {
        MojangNames mojang = new MojangNames(WebPlayer.invalid());
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(failing(new ApiClientException(404, "Player not found", "NOT_FOUND"))), INLINE,
                mojang, true);

        assertEquals(Optional.empty(), lookup.lookupPlayer("Steve").join());

        assertEquals(Collections.emptyList(), mojang.lookedUp);
    }

    @Test
    void anUnreachableBackendFallsBackToMojangOnlyWhenTheOwnerAllowsIt() {
        FakeModlHttpClient unreachable = failing(new PanelUnavailableException("/v3", 503, "unavailable"));
        MojangNames allowed = new MojangNames(WebPlayer.invalid());
        MojangNames refused = new MojangNames(WebPlayer.invalid());
        List<Runnable> queued = new ArrayList<>();

        CompletableFuture<Optional<AbstractPlayer>> fallback = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(unreachable), queued::add, allowed, true).lookupPlayer("Steve");
        CompletableFuture<Optional<AbstractPlayer>> refusal = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(unreachable), queued::add, refused, false).lookupPlayer("Steve");

        assertEquals(Collections.emptyList(), allowed.lookedUp);
        assertEquals(1, queued.size());
        queued.get(0).run();

        assertEquals(Optional.empty(), fallback.join());
        assertEquals(Collections.singletonList("Steve"), allowed.lookedUp);
        assertThrows(CompletionException.class, refusal::join);
        assertEquals(Collections.emptyList(), refused.lookedUp);
    }

    @Test
    void aMojangProfileBecomesAnOfflinePlayerOnEveryPlatform() {
        UUID uuid = UUID.randomUUID();
        MojangNames mojang = new MojangNames(new WebPlayer("Steve", uuid, null, null, true));
        PlayerLookupService lookup = new PlayerLookupService(new FakePlatform(),
                TestHttpClients.connected(failing(new PanelUnavailableException("/v3", 503, "unavailable"))), INLINE,
                mojang, true);

        AbstractPlayer player = lookup.lookupPlayer("steve").join().orElse(null);

        assertEquals(Collections.singletonList("steve"), mojang.lookedUp);
        assertEquals(uuid, player == null ? null : player.getUuid());
        assertEquals("Steve", player == null ? null : player.getUsername());
        assertFalse(player == null || player.isOnline());
    }

    private static WebPlayer noMojangLookup(String name) {
        throw new AssertionError("no Mojang lookup expected for " + name);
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

    private static final class MojangNames implements Function<String, WebPlayer> {
        private final List<String> lookedUp = new ArrayList<>();
        private final WebPlayer answer;

        private MojangNames(WebPlayer answer) {
            this.answer = answer;
        }

        @Override
        public WebPlayer apply(String name) {
            lookedUp.add(name);
            return answer;
        }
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
