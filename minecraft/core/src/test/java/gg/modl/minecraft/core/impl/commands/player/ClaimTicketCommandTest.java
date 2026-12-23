package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.ClaimTicketRequest;
import gg.modl.minecraft.api.http.response.ClaimTicketResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaimTicketCommandTest {
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174200");

    @Test
    void aClaimWhileThePanelCannotBeReachedAnswersPanelUnavailable() {
        FakeCommandActor actor = claimFailingWith(new PanelUnavailableException("/v1/minecraft/tickets/claim", 0,
                "Connection refused"));

        assertEquals(Arrays.asList("messages.claiming_ticket", "api_errors.panel_unavailable"), actor.messages());
    }

    @Test
    void aClaimWhileTheDatabaseMovesAnswersDatabaseMoving() {
        FakeCommandActor actor = claimFailingWith(new PanelUnavailableException("/v1/minecraft/tickets/claim", 503,
                "Database moving", "DATABASE_MOVING"));

        assertEquals(Arrays.asList("messages.claiming_ticket", "api_errors.database_moving"), actor.messages());
    }

    private static FakeCommandActor claimFailingWith(RuntimeException failure) {
        CompletableFuture<ClaimTicketResponse> future = new CompletableFuture<>();
        ModlHttpClient httpClient = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<ClaimTicketResponse> claimTicket(ClaimTicketRequest request) {
                return future;
            }
        };
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(PLAYER, "modlplayer", true));
        MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);
        ClaimTicketCommand command = new ClaimTicketCommand(platform, TestHttpClients.connected(httpClient), locale,
                null, new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())));
        FakeCommandActor actor = new FakeCommandActor(PLAYER, "modlplayer");

        command.claimTicket(actor, "ABC-123456", "key");
        future.completeExceptionally(failure);
        return actor;
    }
}
