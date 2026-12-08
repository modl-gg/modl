package gg.modl.minecraft.core.impl.http;

import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.core.support.TestConnections;
import gg.modl.proto.modl.v1.PendingStatWipe;
import gg.modl.proto.modl.v1.PlayerLoginCheckResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginBusyRetryTest {
    private static final long WAIT_SECONDS = 10;
    private static final Duration MAX_WAIT = Duration.ofSeconds(2);
    private static final String PUNISHMENT_ID = "punishment-1";
    private static final byte[] SUCCESS_BODY = PlayerLoginCheckResponse.newBuilder()
            .addPendingStatWipes(PendingStatWipe.newBuilder()
                    .setMinecraftUuid("123e4567-e89b-12d3-a456-426614174000")
                    .setUsername("modltester")
                    .setPunishmentId(PUNISHMENT_ID))
            .build().toByteArray();
    private static final byte[] BUSY_BODY = new byte[0];

    private final AtomicInteger requests = new AtomicInteger();
    private HttpServer server;
    private ModlHttpClientV3Impl client;
    private int busyResponses;
    private String retryAfter = "0";

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            boolean busy = requests.incrementAndGet() <= busyResponses;
            if (busy && retryAfter != null) exchange.getResponseHeaders().add("Retry-After", retryAfter);
            byte[] body = busy ? BUSY_BODY : SUCCESS_BODY;
            exchange.sendResponseHeaders(busy ? 503 : 200, body.length == 0 ? -1 : body.length);
            if (body.length > 0) exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new ModlHttpClientV3Impl(TestConnections.to(serverUrl(), "api-key"), false);
    }

    @AfterEach
    void stopServer() {
        client.shutdown();
        server.stop(0);
    }

    @Test
    void aBusyLoginIsRetriedOnceOnTheLoginLane() throws Exception {
        busyResponses = 1;

        assertEquals(PUNISHMENT_ID, client.loginCheck(login()).get(WAIT_SECONDS, TimeUnit.SECONDS)
                .getPendingStatWipes().get(0).getPunishmentId());
        assertEquals(2, requests.get());
    }

    @Test
    void aSecondBusyAnswerFailsTheLogin() {
        busyResponses = 2;

        assertLoginUnavailable();
        assertEquals(2, requests.get());
    }

    @Test
    void anUnavailableAnswerWithoutRetryAfterIsNotRetried() {
        busyResponses = 1;
        retryAfter = null;

        assertLoginUnavailable();
        assertEquals(1, requests.get());
    }

    @Test
    void theWaitIsCappedAndOnlyAppliesToBusyAnswers() {
        BusyRetry retry = BusyRetry.onceWaitingAtMost(MAX_WAIT);

        assertEquals(Optional.of(Duration.ofSeconds(1)), retry.delayBeforeRetry(503, "1"));
        assertEquals(Optional.of(MAX_WAIT), retry.delayBeforeRetry(503, "120"));
        assertEquals(Optional.empty(), retry.delayBeforeRetry(429, "1"));
        assertEquals(Optional.empty(), retry.delayBeforeRetry(503, "soon"));
        assertEquals(Optional.empty(), BusyRetry.NEVER.delayBeforeRetry(503, "1"));
    }

    private void assertLoginUnavailable() {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> client.loginCheck(login()).get(WAIT_SECONDS, TimeUnit.SECONDS));
        assertInstanceOf(PanelUnavailableException.class, failure.getCause());
    }

    private String serverUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static PlayerLoginRequest login() {
        return new PlayerLoginRequest("123e4567-e89b-12d3-a456-426614174000", "modltester", "127.0.0.1", null, "hub");
    }
}
