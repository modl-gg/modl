package gg.modl.minecraft.core.impl.http;

import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginLaneRecoveryTest {
    private static final long WAIT_SECONDS = 10;
    private static final int FAILURES_THAT_OPEN_THE_BREAKER = 5;
    private static final Duration LONGEST_REFUSAL_AFTER_RECOVERY = Duration.ofSeconds(2);

    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger status = new AtomicInteger(500);
    private final AtomicLong now = new AtomicLong();
    private HttpServer server;
    private ModlHttpClientV3Impl client;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new ModlHttpClientV3Impl(
                TestConnections.to("http://127.0.0.1:" + server.getAddress().getPort(), "api-key"), false, now::get);
    }

    @AfterEach
    void stopServer() {
        client.shutdown();
        server.stop(0);
    }

    @Test
    void loginsReachTheBackendAgainWithinTwoSecondsOfAnOutage() {
        for (int failure = 0; failure < FAILURES_THAT_OPEN_THE_BREAKER; failure++) {
            assertLoginFailsWith(PanelUnavailableException.class);
        }
        assertLoginFailsWith(PanelUnavailableException.class);
        assertEquals(FAILURES_THAT_OPEN_THE_BREAKER, requests.get());

        status.set(404);
        now.addAndGet(LONGEST_REFUSAL_AFTER_RECOVERY.toNanos());

        assertLoginFailsWith(ApiClientException.class);
        assertLoginFailsWith(ApiClientException.class);
        assertEquals(FAILURES_THAT_OPEN_THE_BREAKER + 2, requests.get());
    }

    private void assertLoginFailsWith(Class<? extends Throwable> expected) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> client.playerLogin(login()).get(WAIT_SECONDS, TimeUnit.SECONDS));
        assertInstanceOf(expected, failure.getCause());
    }

    private static PlayerLoginRequest login() {
        return new PlayerLoginRequest("123e4567-e89b-12d3-a456-426614174000", "modltester", "127.0.0.1", null, "hub");
    }
}
