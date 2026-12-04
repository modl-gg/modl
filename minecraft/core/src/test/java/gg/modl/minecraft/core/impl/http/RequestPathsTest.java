package gg.modl.minecraft.core.impl.http;

import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.PlayerGetRequest;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestPathsTest {
    private final AtomicReference<String> requested = new AtomicReference<>();
    private HttpServer server;
    private String origin;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requested.set(exchange.getRequestURI().toString());
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        origin = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void aSegmentEncodesEveryCharacterThatWouldChangeTheRequestTarget() {
        assertEquals("X%23", RequestPaths.segment("X#"));
        assertEquals("X%3Fa%3Db", RequestPaths.segment("X?a=b"));
        assertEquals("a%26b", RequestPaths.segment("a&b"));
        assertEquals("100%25", RequestPaths.segment("100%"));
        assertEquals("two%20words", RequestPaths.segment("two words"));
        assertEquals("a%2Fb", RequestPaths.segment("a/b"));
        assertEquals("%C3%A9t%C3%A9", RequestPaths.segment("été"));
        assertEquals("%2E%2E", RequestPaths.segment(".."));
        assertEquals("ABCD1234", RequestPaths.segment("ABCD1234"));
    }

    @Test
    void aQueryValueKeepsItsParameterBoundaries() {
        assertEquals("Steve%26queryMojang%3Dfalse", RequestPaths.query("Steve&queryMojang=false"));
        assertEquals("two+words", RequestPaths.query("two words"));
        assertEquals("%23", RequestPaths.query("#"));
    }

    @Test
    void theClientEncodesTheUsernameItLooksUpAndSendsTheMojangChoice() throws Exception {
        assertLooksUpEncodedUsername(new ModlHttpClientV3Impl(TestConnections.to(origin, "api-key"), false), "/v3", false);
        assertLooksUpEncodedUsername(new ModlHttpClientV3Impl(TestConnections.to(origin, "api-key"), false), "/v3", true);
    }

    @Test
    void theClientSendsTheMojangChoiceForAUuidLookup() throws Exception {
        assertLooksUpUuid(new ModlHttpClientV3Impl(TestConnections.to(origin, "api-key"), false), "/v3", false);
        assertLooksUpUuid(new ModlHttpClientV3Impl(TestConnections.to(origin, "api-key"), false), "/v3", true);
    }

    private void assertLooksUpEncodedUsername(ModlHttpClient client, String basePath, boolean queryMojang)
            throws Exception {
        try {
            client.getPlayer(new PlayerNameRequest("Steve&queryMojang=false#x", queryMojang))
                    .handle((response, failure) -> response)
                    .get(5, TimeUnit.SECONDS);
        } finally {
            client.shutdown();
        }

        URI target = URI.create(requested.get());
        assertEquals(basePath + "/minecraft/players/by-name", target.getRawPath());
        assertEquals("username=Steve%26queryMojang%3Dfalse%23x&queryMojang=" + queryMojang, target.getRawQuery());
    }

    private void assertLooksUpUuid(ModlHttpClient client, String basePath, boolean queryMojang) throws Exception {
        String uuid = "123e4567-e89b-12d3-a456-426614174000";
        try {
            client.getPlayer(new PlayerGetRequest(uuid, queryMojang))
                    .handle((response, failure) -> response)
                    .get(5, TimeUnit.SECONDS);
        } finally {
            client.shutdown();
        }

        URI target = URI.create(requested.get());
        assertEquals(basePath + "/minecraft/players", target.getRawPath());
        assertEquals("minecraftUuid=" + uuid + "&queryMojang=" + queryMojang, target.getRawQuery());
    }
}
