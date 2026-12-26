package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class RequestLaneShutdownTest {
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    private ScriptedPanel panel;
    private ModlHttpClientV3Impl client;

    @BeforeEach
    void startPanel() throws IOException {
        panel = new ScriptedPanel();
        client = new ModlHttpClientV3Impl(TestConnections.to(panel.origin(), "api-key"), false);
    }

    @AfterEach
    void stopPanel() throws IOException {
        client.shutdown();
        panel.close();
    }

    @Test
    void everyLaneStopsAcceptingBeforeAnyIsAwaited() {
        client.stopAccepting();

        for (CompletableFuture<?> request : Arrays.<CompletableFuture<?>>asList(client.loginCheck(login()),
                client.getPunishmentTypes(), client.getPlayerStanding(PLAYER))) {
            assertTrue(request.isDone());
            assertInstanceOf(PanelUnavailableException.class, request.handle((answer, failure) -> failure).join());
        }
        assertEquals(Collections.emptyList(), panel.requests());
    }

    @Test
    void aRequestThatIsAlreadyRunningFinishes() throws Exception {
        CompletableFuture<Void> running = client.updatePlayerServer(PLAYER.toString(), "lobby");

        client.stopAccepting();
        panel.answers(ScriptedPanel.response(200, ""));
        client.awaitStopped(System.nanoTime() + TimeUnit.SECONDS.toNanos(ScriptedPanel.WAIT_SECONDS));

        assertTrue(running.isDone());
        running.get();
    }

    private static PlayerLoginRequest login() {
        return new PlayerLoginRequest(PLAYER.toString(), "modltester", "127.0.0.1", null, "hub");
    }
}
