package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BrokenResponseBodyTest {
    private static final String PLAYER = "123e4567-e89b-12d3-a456-426614174000";
    private static final String NOTHING_AFTER_THE_HEADERS = "HTTP/1.1 200 OK\r\nContent-Length: 10\r\n\r\n";
    private static final String HALF_A_BODY = "HTTP/1.1 200 OK\r\nContent-Length: 10\r\n\r\nhalf!";
    private static final String A_CUT_CHUNK = "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\na\r\nhalf!";
    private static final int FAILURES_BELOW_THE_BREAKER = 4;

    private ScriptedPanel panel;
    private BackendConnections connections;
    private ModlHttpClientV3Impl client;

    @BeforeEach
    void startPanel() throws IOException {
        panel = new ScriptedPanel();
        connections = TestConnections.to(panel.origin(), "api-key");
        client = new ModlHttpClientV3Impl(connections, false);
    }

    @AfterEach
    void stopPanel() throws IOException {
        client.shutdown();
        panel.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {NOTHING_AFTER_THE_HEADERS, HALF_A_BODY, A_CUT_CHUNK})
    void aLoginCheckWhoseAnswerBreaksOffFails(String answer) {
        panel.answersAndCloses(answer);

        assertInstanceOf(PanelUnavailableException.class, failureOf(client.loginCheck(login())));
    }

    @Test
    void aBrokenAnswerCountsOnceForTheCircuitBreaker() throws Exception {
        for (int i = 0; i < FAILURES_BELOW_THE_BREAKER; i++) {
            panel.answersAndCloses(HALF_A_BODY);
            failureOf(client.loginCheck(login()));
        }
        panel.answersAndCloses(ScriptedPanel.response(200, ""));

        assertNotNull(client.loginCheck(login()).get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void anEmptyCompleteAnswerIsValid() throws Exception {
        panel.answers(ScriptedPanel.response(200, ""));

        assertNotNull(client.loginCheck(login()).get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void aCallWithoutAResultSucceedsOnceThePanelAcceptedIt() throws Exception {
        panel.answersAndCloses(HALF_A_BODY);

        client.updatePlayerServer(PLAYER, "lobby").get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    void aRefusalWhoseBodyBreaksOffStaysARefusal() {
        panel.answersAndCloses(ScriptedPanel.response(404, 10, "half!"));

        ApiClientException refusal = assertInstanceOf(ApiClientException.class, failureOf(client.loginCheck(login())));
        assertEquals(404, refusal.getStatusCode());
    }

    @Test
    void aRejectedKeyIsReportedForAPost() {
        AtomicInteger rejections = new AtomicInteger();
        connections.onKeyRejected(rejections::incrementAndGet);
        panel.answers(ScriptedPanel.response(401, "{}"));

        ApiClientException refusal = assertInstanceOf(ApiClientException.class, failureOf(client.loginCheck(login())));
        assertEquals(401, refusal.getStatusCode());
        assertEquals(1, rejections.get());
    }

    private static Throwable failureOf(CompletableFuture<?> request) {
        return assertThrows(ExecutionException.class,
                () -> request.get(ScriptedPanel.WAIT_SECONDS, TimeUnit.SECONDS)).getCause();
    }

    private static PlayerLoginRequest login() {
        return new PlayerLoginRequest(PLAYER, "modltester", "127.0.0.1", null, "hub");
    }
}
