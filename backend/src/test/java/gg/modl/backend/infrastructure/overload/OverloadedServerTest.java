package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.instance.MinecraftCredentialVerifier;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.apache.catalina.Context;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;

class OverloadedServerTest {
    private static final String PUBLIC_ROUTE = "/v1/public/tickets";
    private static final String LARGE_ANSWER = "/v1/public/large";
    private static final String HEALTH = "/v1/health";
    private static final String KEY = "plugin-key";
    private static final int LARGE_ANSWER_BYTES = 3 * 1024 * 1024;
    private static final int CONNECTIONS = 400;
    private static final int MOST_PUBLIC_CONNECTIONS = 1_024;
    private static final int LINUX_SEND_BUFFER = 16 * 1024;
    private static final int HEADER_BYTES = 4 * 1024;
    private static final int SMALLEST_RECEIVE_BUFFER = 1024;
    private static final long WAIT_SECONDS = 20;
    private static final int SOON_MILLIS = 5_000;
    private static final String CHUNKED_LOGIN_CHECK = "POST " + RESTMappingV3.MINECRAFT_LOGIN_CHECK + " HTTP/1.1\r\nHost: modl\r\n"
        + RequestHeader.API_KEY + ": " + KEY + "\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked\r\n\r\n";

    @TempDir
    Path baseDirectory;

    private final MemoryBudget budget = new MemoryBudget(MemoryBudget.SMALLEST);
    private final List<Socket> attackers = new ArrayList<>();
    private final HttpClient http = HttpClient.newHttpClient();
    private final Connector pluginConnector = new Connector(new LocalPluginProtocol());
    private Tomcat tomcat;

    @BeforeEach
    void start() throws Exception {
        MinecraftCredentialVerifier credentials = mock(MinecraftCredentialVerifier.class);
        when(credentials.isValid(KEY)).thenReturn(true);
        ClientNetworkResolver networks = mock(ClientNetworkResolver.class);
        when(networks.publicNetwork(ArgumentMatchers.any())).thenReturn(ClientNetwork.unknown());
        Refusals refusals = new Refusals(new ProtobufErrorResponseWriter());
        tomcat = new Tomcat();
        tomcat.setBaseDir(baseDirectory.toString());
        Connector connector = new Connector(CappedHttpProtocol.class.getName());
        connector.setPort(0);
        connector.setProperty("maxConnections", String.valueOf(MOST_PUBLIC_CONNECTIONS));
        connector.setProperty("socket.txBufSize", String.valueOf(LINUX_SEND_BUFFER));
        connector.getProtocolHandler().setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        tomcat.setConnector(connector);
        pluginConnector.setPort(0);
        tomcat.getService().addConnector(pluginConnector);
        Context context = tomcat.addContext("", baseDirectory.toString());
        filter(context, "admission", new RequestAdmissionFilter(new RequestLanes(credentials, new PluginNetworks()), new RequestSlots(Duration.ofMillis(100)),
            budget, networks, refusals));
        filter(context, "body", new RequestBodyFilter(budget, refusals));
        Tomcat.addServlet(context, "answers", new AnsweringServlet());
        context.addServletMapping("/*", "answers");
        tomcat.start();
    }

    @AfterEach
    void stop() throws Exception {
        for (Socket attacker : attackers) {
            attacker.close();
        }
        tomcat.stop();
        tomcat.destroy();
    }

    @Test
    void unfinishedBodiesNeverStopLoginChecksOrHealth() throws Exception {
        for (int count = 0; count < CONNECTIONS; count++) {
            attack("POST " + PUBLIC_ROUTE + " HTTP/1.1\r\nHost: modl\r\nContent-Type: application/json\r\nContent-Length: 1000000\r\n\r\n[\""
                + "a".repeat(200_000));
        }
        await(() -> budget.used() > budget.shareOf(RequestLane.PUBLIC) / 2);

        assertThat(budget.used()).isLessThanOrEqualTo(
            budget.shareOf(RequestLane.PUBLIC) + RequestLane.PUBLIC.getSlots() * MemoryLease.ALWAYS_GRANTED);
        assertThat(get(HEALTH).statusCode()).isEqualTo(200);
        assertThat(loginCheck().statusCode()).isEqualTo(200);

        disconnectAttackers();
        await(() -> budget.used() == 0);
        assertThat(get(PUBLIC_ROUTE).statusCode()).isEqualTo(200);
    }

    @Test
    void pausedReadersNeverHoldMoreThanTheirShare() throws Exception {
        assertThat(get(LARGE_ANSWER).body()).hasSize(LARGE_ANSWER_BYTES);
        for (int count = 0; count < CONNECTIONS; count++) {
            attack("GET " + LARGE_ANSWER + " HTTP/1.1\r\nHost: modl\r\n\r\n");
        }
        await(() -> budget.used() > 0);

        assertThat(budget.used()).isLessThanOrEqualTo(
            budget.shareOf(RequestLane.PUBLIC) + RequestLane.PUBLIC.getSlots() * MemoryLease.ALWAYS_GRANTED);
        assertThat(loginCheck().statusCode()).isEqualTo(200);

        disconnectAttackers();
        await(() -> budget.used() == 0);
        assertThat(get(LARGE_ANSWER).body()).hasSize(LARGE_ANSWER_BYTES);
    }

    @Test
    void aStrangerWithoutAKeyIsNotALoginCheck() throws Exception {
        for (int count = 0; count < CONNECTIONS; count++) {
            attack("POST " + RESTMappingV3.MINECRAFT_LOGIN_CHECK + " HTTP/1.1\r\nHost: modl\r\nContent-Length: 1000\r\n\r\nx");
        }
        await(() -> budget.used() > 0);

        assertThat(loginCheck().statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET " + HEALTH, "OPTIONS *"})
    void unreadBodiesNeverHoldTheThreadsOfOthers(String request) throws Exception {
        for (int count = 0; count < CONNECTIONS; count++) {
            attack(request + " HTTP/1.1\r\nHost: modl\r\nContent-Length: 1000\r\n\r\nx");
        }

        HttpResponse<String> health = http.send(HttpRequest.newBuilder(uri(HEALTH)).timeout(Duration.ofSeconds(5)).build(),
            HttpResponse.BodyHandlers.ofString());

        assertThat(health.statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET " + HEALTH, "OPTIONS *", "TRACE " + PUBLIC_ROUTE})
    void anAnswerWithoutASlotEndsItsConnection(String request) throws Exception {
        assertThat(answersTo((request + " HTTP/1.1\r\nHost: modl\r\n\r\n").repeat(100))).isEqualTo(1);
    }

    @Test
    void aStrangerInThePanelGetsOneAnswerPerConnection() throws Exception {
        assertThat(answersTo("GET /v1/panel/tickets HTTP/1.1\r\nHost: modl\r\n\r\n".repeat(100))).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {HEALTH, "/v1/panel/tickets"})
    void answersNobodyReadsNeverHoldTheThreadsOfOthers(String path) throws Exception {
        for (int count = 0; count < CONNECTIONS; count++) {
            attack("");
            keepAsking(attackers.getLast(), ("GET " + path + " HTTP/1.1\r\nHost: modl\r\n\r\n").repeat(100));
        }
        TimeUnit.SECONDS.sleep(2);

        assertThat(loginCheck().statusCode()).isEqualTo(200);
    }

    @Test
    void theLocalPluginIsAnsweredWhileEveryPublicConnectionIsTaken() throws Exception {
        for (int count = 0; count < MOST_PUBLIC_CONNECTIONS * 2; count++) {
            attack("GET " + HEALTH);
        }

        assertThat(send(HttpRequest.newBuilder(pluginUri(HEALTH))).statusCode()).isEqualTo(200);
        assertThat(send(HttpRequest.newBuilder(pluginUri(RESTMappingV3.MINECRAFT_LOGIN_CHECK)).header(RequestHeader.API_KEY, KEY)
            .POST(HttpRequest.BodyPublishers.ofString("player"))).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {PUBLIC_ROUTE, "/v1/panel/tickets", "/index.html"})
    void thePortOfTheLocalPluginServesOnlyThePlugin(String path) throws Exception {
        assertThat(send(HttpRequest.newBuilder(pluginUri(path))).statusCode()).isEqualTo(404);
        assertThat(pluginConnector.getProperty("address")).isEqualTo(InetAddress.getLoopbackAddress());
    }

    @Test
    void onlyTheLocalPluginKeepsItsConnectionsToTheLocalPort() throws Exception {
        String request = "POST " + RESTMappingV3.MINECRAFT_LOGIN_CHECK + " HTTP/1.1\r\nHost: modl\r\nContent-Length: 0\r\n" + RequestHeader.API_KEY + ": ";

        assertThat(answersFrom(pluginConnector, (request + "wrong\r\n\r\n").repeat(3))).isEqualTo(1);
        assertThat(answersFrom(pluginConnector, (request + KEY + "\r\n\r\n").repeat(3) + request + "wrong\r\n\r\n")).isEqualTo(4);
        assertThat(answersFrom(pluginConnector, ("GET " + RESTMappingV1.REALTIME_WS + " HTTP/1.1\r\nHost: modl\r\n\r\n").repeat(3))).isEqualTo(1);
    }

    @Test
    void aConnectionThatAsksNothingIsClosedOnTheLocalPort() throws Exception {
        assertThat(answersFrom(pluginConnector, "")).isZero();
    }

    @Test
    void aRefusedClientStillReadsItsAnswerAndKeepsItsConnection() throws Exception {
        String refused = "POST " + PUBLIC_ROUTE + " HTTP/1.1\r\nHost: modl\r\nContent-Type: multipart/form-data\r\nContent-Length: 4\r\n\r\nform";
        try (Socket client = new Socket(InetAddress.getLoopbackAddress(), tomcat.getConnector().getLocalPort())) {
            client.setSoTimeout((int) TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            client.getOutputStream().write(refused.repeat(2).getBytes(StandardCharsets.US_ASCII));
            client.shutdownOutput();

            assertThat(new String(client.getInputStream().readAllBytes(), StandardCharsets.US_ASCII))
                .containsSubsequence("HTTP/1.1 415", "HTTP/1.1 415");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1;a", "1\r\n[\r\n0\r\nAge"})
    void aChunkedBodyWithExtrasIsRefusedAtOnce(String unfinished) throws Exception {
        for (Connector connector : List.of(tomcat.getConnector(), pluginConnector)) {
            try (Socket client = new Socket(InetAddress.getLoopbackAddress(), connector.getLocalPort())) {
                client.setSoTimeout(SOON_MILLIS);
                client.getOutputStream().write((CHUNKED_LOGIN_CHECK + unfinished).getBytes(StandardCharsets.US_ASCII));

                assertThat(client.getInputStream().readNBytes("HTTP/1.1 4".length())).asString().isEqualTo("HTTP/1.1 4");
            }
        }
    }

    @Test
    void aPlainChunkedBodyArrives() throws Exception {
        for (Connector connector : List.of(tomcat.getConnector(), pluginConnector)) {
            assertThat(answersFrom(connector, (CHUNKED_LOGIN_CHECK + "3\r\n[1,\r\n2\r\n2]\r\n0\r\n\r\n").repeat(2)
                + CHUNKED_LOGIN_CHECK + "1;a")).isEqualTo(3);
        }
    }

    private static void keepAsking(Socket attacker, String requests) {
        Thread.ofPlatform().daemon().start(() -> {
            try {
                while (!attacker.isClosed()) {
                    attacker.getOutputStream().write(requests.getBytes(StandardCharsets.US_ASCII));
                }
            } catch (IOException refused) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private long answersTo(String requests) throws IOException {
        return answersFrom(tomcat.getConnector(), requests);
    }

    private static long answersFrom(Connector connector, String requests) throws IOException {
        try (Socket client = new Socket(InetAddress.getLoopbackAddress(), connector.getLocalPort())) {
            client.setSoTimeout((int) TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            client.getOutputStream().write(requests.getBytes(StandardCharsets.US_ASCII));
            BufferedReader answers = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
            return answers.lines().filter(line -> line.contains("HTTP/1.1 ")).count();
        }
    }

    private void attack(String request) throws IOException {
        Socket attacker = new Socket();
        attacker.setReceiveBufferSize(SMALLEST_RECEIVE_BUFFER);
        attacker.setSoLinger(true, 0);
        attacker.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), tomcat.getConnector().getLocalPort()));
        attackers.add(attacker);
        try {
            attacker.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
        } catch (SocketException refused) {
            attacker.close();
        }
    }

    private void disconnectAttackers() throws IOException {
        for (Socket attacker : attackers) {
            attacker.close();
        }
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)));
    }

    private HttpResponse<String> loginCheck() throws Exception {
        return send(HttpRequest.newBuilder(uri(RESTMappingV3.MINECRAFT_LOGIN_CHECK)).header(RequestHeader.API_KEY, KEY)
            .POST(HttpRequest.BodyPublishers.ofString("player")));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.timeout(Duration.ofSeconds(WAIT_SECONDS)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + tomcat.getConnector().getLocalPort() + path);
    }

    private URI pluginUri(String path) {
        return URI.create("http://127.0.0.1:" + pluginConnector.getLocalPort() + path);
    }

    private static void await(BooleanSupplier reached) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!reached.getAsBoolean() && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        assertThat(reached.getAsBoolean()).isTrue();
    }

    private static void filter(Context context, String name, Filter filter) {
        FilterDef definition = new FilterDef();
        definition.setFilterName(name);
        definition.setFilter(filter);
        context.addFilterDef(definition);
        FilterMap mapping = new FilterMap();
        mapping.setFilterName(name);
        mapping.addURLPattern("/*");
        context.addFilterMap(mapping);
    }

    private static final class AnsweringServlet extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("application/json");
            response.setHeader("X-Padding", "x".repeat(HEADER_BYTES));
            int size = request.getRequestURI().equals(LARGE_ANSWER) ? LARGE_ANSWER_BYTES : 2;
            if (!request.getRequestURI().equals(HEALTH)) {
                request.getInputStream().readAllBytes();
            }
            response.getOutputStream().write("1".repeat(size).getBytes(StandardCharsets.US_ASCII));
        }
    }
}
