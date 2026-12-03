package gg.modl.minecraft.core.impl.http;

import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.api.PlayerNoteKind;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.CreatePlayerNoteRequest;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractModlHttpTransportRedirectTest {
    private static final int FOUND = 302;
    private static final int OK = 200;
    private static final long NO_BODY = -1;
    private static final String TARGET = "123e4567-e89b-12d3-a456-426614174000";

    private final List<String> backendRequests = new CopyOnWriteArrayList<>();
    private final AtomicInteger elsewhereRequests = new AtomicInteger();
    private HttpServer backend;
    private HttpServer elsewhere;
    private String location;

    @BeforeEach
    void startServers() throws IOException {
        elsewhere = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        elsewhere.createContext("/", exchange -> {
            elsewhereRequests.incrementAndGet();
            exchange.sendResponseHeaders(OK, NO_BODY);
            exchange.close();
        });
        elsewhere.start();
        location = "http://127.0.0.1:" + elsewhere.getAddress().getPort() + "/captured";

        backend = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        backend.createContext("/", exchange -> {
            backendRequests.add(exchange.getRequestMethod());
            exchange.getResponseHeaders().add("Location", location);
            exchange.sendResponseHeaders(FOUND, NO_BODY);
            exchange.close();
        });
        backend.start();
    }

    @AfterEach
    void stopServers() {
        backend.stop(0);
        elsewhere.stop(0);
    }

    @Test
    void theJsonRoutesFailAPostThatIsRedirectedAndNeverSendTheKeyOnward() {
        LegacyJsonRoutes routes = new LegacyJsonRoutes(connections(), false);
        try {
            assertRedirectRefused(() -> routes.generateStaff2faToken(TARGET, "127.0.0.1"));
        } finally {
            routes.shutdown();
        }
    }

    @Test
    void theProtobufClientFailsAPostThatIsRedirectedAndNeverSendsTheKeyOnward() {
        ModlHttpClient client = new ModlHttpClientV3Impl(connections(), false);
        try {
            assertRedirectRefused(() -> client.createPlayerNote(
                    new CreatePlayerNoteRequest(TARGET, "Mod", ActionIssuer.console(), PlayerNoteKind.NOTE, "Note")));
        } finally {
            client.shutdown();
        }
    }

    private void assertRedirectRefused(Supplier<CompletableFuture<?>> post) {
        ExecutionException failure = assertThrows(ExecutionException.class, () -> post.get().get(5, TimeUnit.SECONDS));

        PanelUnavailableException redirect = assertInstanceOf(PanelUnavailableException.class, failure.getCause());
        assertEquals(FOUND, redirect.getStatusCode());
        assertTrue(redirect.getMessage().contains(location));
        assertEquals(1, backendRequests.size());
        assertEquals("POST", backendRequests.get(0));
        assertEquals(0, elsewhereRequests.get());
    }

    private BackendConnections connections() {
        return TestConnections.to("http://127.0.0.1:" + backend.getAddress().getPort(), "api-key");
    }
}
