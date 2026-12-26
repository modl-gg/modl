package gg.modl.backend.instance.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sun.net.httpserver.HttpServer;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.net.CheckedAddressResolver;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.support.ClosedPort;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PublicUrlProbeTest {
    private static final String PROBE_PREFIX = "/v1/public/setup/probe/";
    private static final int MAX_RUNNING_CHECKS = 32;
    private static final Duration AT_ONCE = Duration.ofSeconds(2);
    private static final Duration SILENCE_LIMIT = Duration.ofSeconds(6);
    private static final Duration TRICKLE_PAUSE = Duration.ofMillis(200);

    private final PublicUrlProbe probe = new PublicUrlProbe(new IdGenerator(), Clock.systemUTC());
    private HttpServer server;

    @AfterEach
    void tearDown() {
        probe.close();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void anOriginThatAnswersItsOwnProbeIsReachable() throws IOException {
        int port = serve(nonce -> probe.recognizes(nonce) ? 204 : 404);

        PublicUrlCheck check = probe.check("HTTP://127.0.0.1:" + port + "/");

        assertThat(check.verdict()).isEqualTo(PublicUrlVerdict.REACHABLE);
        assertThat(check.normalizedUrl()).isEqualTo("http://127.0.0.1:" + port);
    }

    @Test
    void anotherServiceAtTheOriginIsReportedAsSuch() throws IOException {
        int port = serve(nonce -> 200);

        assertThat(probe.check("http://127.0.0.1:" + port).verdict()).isEqualTo(PublicUrlVerdict.OTHER_SERVICE);
    }

    @Test
    void redirectsAreNeverFollowed() throws IOException {
        int port = serve(nonce -> 302);

        assertThat(probe.check("http://127.0.0.1:" + port).verdict()).isEqualTo(PublicUrlVerdict.OTHER_SERVICE);
    }

    @Test
    void aClosedPortIsUnreachable() throws IOException {
        try (ClosedPort closed = new ClosedPort()) {
            assertThat(probe.check("http://127.0.0.1:" + closed.port()).verdict()).isEqualTo(PublicUrlVerdict.UNREACHABLE);
        }
    }

    @Test
    void anAnswerWhoseBodyNeverEndsIsJudgedByItsStatusAtOnce() throws IOException {
        assertThat(verdictOfAnOpenAnswer("HTTP/1.1 200 OK\r\nContent-Length: 1000000\r\n\r\nsome"))
            .isEqualTo(PublicUrlVerdict.OTHER_SERVICE);
        assertThat(verdictOfAnOpenAnswer("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n4\r\nsome\r\n"))
            .isEqualTo(PublicUrlVerdict.OTHER_SERVICE);
    }

    @Test
    void aCheckNeverOffersToUpgradeItsConnectionBecauseSomeProxiesDropSuchRequests() throws IOException {
        try (ServerSocket listener = listening()) {
            CompletableFuture<PublicUrlVerdict> running = checkInBackground(listener);
            try (Socket accepted = listener.accept();
                 BufferedReader request = new BufferedReader(new InputStreamReader(accepted.getInputStream(), StandardCharsets.US_ASCII))) {
                List<String> headers = request.lines().takeWhile(line -> !line.isEmpty()).toList();

                assertThat(headers).contains("Connection: close").noneMatch(line -> line.startsWith("Upgrade:"));
            }
            assertThat(running.join()).isEqualTo(PublicUrlVerdict.UNREACHABLE);
        }
    }

    @Test
    void aServerThatNeverAnswersIsUnreachableWithinTheDeadline() throws IOException {
        try (ServerSocket silent = listening()) {
            PublicUrlVerdict verdict = assertTimeoutPreemptively(SILENCE_LIMIT, () -> probe.check(urlOf(silent)).verdict());

            assertThat(verdict).isEqualTo(PublicUrlVerdict.UNREACHABLE);
        }
    }

    @Test
    void aServerThatTricklesItsHeadersIsUnreachableWithinTheDeadline() throws IOException {
        try (ServerSocket trickling = listening()) {
            Thread.ofVirtual().start(() -> trickle(trickling));

            PublicUrlVerdict verdict = assertTimeoutPreemptively(SILENCE_LIMIT, () -> probe.check(urlOf(trickling)).verdict());

            assertThat(verdict).isEqualTo(PublicUrlVerdict.UNREACHABLE);
        }
    }

    @Test
    void closingEndsARunningCheckAtOnce() throws IOException {
        try (ServerSocket silent = listening()) {
            CompletableFuture<PublicUrlVerdict> running = checkInBackground(silent);
            try (Socket accepted = silent.accept()) {
                assertThat(accepted.isConnected()).isTrue();

                PublicUrlVerdict verdict = assertTimeoutPreemptively(AT_ONCE, () -> {
                    probe.close();
                    return running.join();
                });

                assertThat(verdict).isEqualTo(PublicUrlVerdict.UNREACHABLE);
            }
        }
    }

    @Test
    void aHostNameWithAnUnderscoreIsChecked() throws IOException {
        PublicUrlProbe resolving = new PublicUrlProbe(new IdGenerator(), Clock.systemUTC(),
            new CheckedAddressResolver(PublicUrlProbeTest::onlyMyPanel, (host, address) -> { }));
        int port = serve(nonce -> resolving.recognizes(nonce) ? 204 : 404);

        assertThat(resolving.check("http://my_panel:" + port).verdict()).isEqualTo(PublicUrlVerdict.REACHABLE);
        assertThat(resolving.check("http://nowhere:" + port).verdict()).isEqualTo(PublicUrlVerdict.UNREACHABLE);
        resolving.close();
    }

    @Test
    void aCheckBeyondTheLimitIsRefusedWithTheTimeToWait() throws IOException {
        try (ServerSocket silent = listening()) {
            List<CompletableFuture<PublicUrlVerdict>> running = new ArrayList<>();
            List<Socket> accepted = new ArrayList<>();
            for (int check = 0; check < MAX_RUNNING_CHECKS; check++) {
                running.add(checkInBackground(silent));
                accepted.add(silent.accept());
            }

            assertThatExceptionOfType(TooManyRequestsException.class)
                .isThrownBy(() -> probe.check(urlOf(silent)))
                .satisfies(refused -> {
                    assertThat(refused.getMachineCode()).isEqualTo("RATE_LIMITED");
                    assertThat(refused.retryAfter()).contains(Duration.ofSeconds(10));
                });

            probe.close();
            assertThat(running).allSatisfy(check -> assertThat(check.join()).isEqualTo(PublicUrlVerdict.UNREACHABLE));
            for (Socket socket : accepted) {
                socket.close();
            }
        }
    }

    @Test
    void anythingButAnHttpOriginIsInvalidAndNeverContacted() {
        assertThat(probe.check("ftp://panel.example.com").verdict()).isEqualTo(PublicUrlVerdict.INVALID);
        assertThat(probe.check("https://panel.example.com/admin").verdict()).isEqualTo(PublicUrlVerdict.INVALID);
        assertThat(probe.check("https://user:pass@panel.example.com").verdict()).isEqualTo(PublicUrlVerdict.INVALID);
    }

    @Test
    void aNonceIsOnlyRecognisedWhileItsProbeIsRunning() throws IOException {
        AtomicReference<String> seen = new AtomicReference<>();
        int port = serve(nonce -> {
            seen.set(nonce);
            return 204;
        });

        probe.check("http://127.0.0.1:" + port);

        assertThat(seen.get()).isNotBlank();
        assertThat(probe.recognizes(seen.get())).isFalse();
    }

    @Test
    void aLocalhostPanelThatListensOnlyOnTheIpv6LoopbackIsReachable() throws IOException {
        byte[] ipv6LoopbackBytes = new byte[16];
        ipv6LoopbackBytes[15] = 1;
        InetAddress ipv6Loopback = InetAddress.getByAddress(ipv6LoopbackBytes);
        assumeTrue(canBind(ipv6Loopback));
        int port = serve(ipv6Loopback, nonce -> probe.recognizes(nonce) ? 204 : 404);

        assertThat(probe.check("http://localhost:" + port).verdict()).isEqualTo(PublicUrlVerdict.REACHABLE);
    }

    @Test
    void everyLoopbackAddressIsTriedOnlyForALoopbackName() {
        HttpOrigin localhost = HttpOrigin.requireExact("http://localhost:3000");
        HttpOrigin publicPanel = HttpOrigin.requireExact("https://panel.example.com");

        assertThat(PublicUrlProbe.addressesOf(localhost)).extracting(HttpOrigin::value)
            .containsExactly("http://localhost:3000", "http://127.0.0.1:3000", "http://[::1]:3000");
        assertThat(PublicUrlProbe.addressesOf(publicPanel)).containsExactly(publicPanel);
    }

    private PublicUrlVerdict verdictOfAnOpenAnswer(String answer) throws IOException {
        try (ServerSocket listener = listening()) {
            CompletableFuture<PublicUrlVerdict> running = checkInBackground(listener);
            try (Socket accepted = listener.accept()) {
                accepted.getOutputStream().write(answer.getBytes(StandardCharsets.US_ASCII));
                accepted.getOutputStream().flush();

                return assertTimeoutPreemptively(AT_ONCE, () -> running.join());
            }
        }
    }

    private CompletableFuture<PublicUrlVerdict> checkInBackground(ServerSocket server) {
        CompletableFuture<PublicUrlVerdict> verdict = new CompletableFuture<>();
        Thread.ofVirtual().start(() -> {
            try {
                verdict.complete(probe.check(urlOf(server)).verdict());
            } catch (RuntimeException e) {
                verdict.completeExceptionally(e);
            }
        });
        return verdict;
    }

    private static void trickle(ServerSocket listener) {
        try (Socket accepted = listener.accept()) {
            accepted.getOutputStream().write("HTTP/1.1 200 OK\r\n".getBytes(StandardCharsets.US_ASCII));
            while (true) {
                accepted.getOutputStream().write("X-More: header\r\n".getBytes(StandardCharsets.US_ASCII));
                Thread.sleep(TRICKLE_PAUSE);
            }
        } catch (IOException checkEnded) {
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ServerSocket listening() throws IOException {
        return new ServerSocket(0, MAX_RUNNING_CHECKS, InetAddress.getByName("127.0.0.1"));
    }

    private static String urlOf(ServerSocket server) {
        return "http://127.0.0.1:" + server.getLocalPort();
    }

    private static InetAddress[] onlyMyPanel(String host) throws UnknownHostException {
        if (!"my_panel".equals(host)) {
            throw new UnknownHostException(host);
        }
        return new InetAddress[] {InetAddress.getLoopbackAddress()};
    }

    private static boolean canBind(InetAddress address) {
        try (ServerSocket socket = new ServerSocket(0, 1, address)) {
            return socket.isBound();
        } catch (IOException e) {
            return false;
        }
    }

    private int serve(StatusForNonce status) throws IOException {
        return serve(InetAddress.getLoopbackAddress(), status);
    }

    private int serve(InetAddress address, StatusForNonce status) throws IOException {
        server = HttpServer.create(new InetSocketAddress(address, 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String nonce = path.startsWith(PROBE_PREFIX) ? path.substring(PROBE_PREFIX.length()) : "";
            int code = status.forNonce(nonce);
            if (code == 302) {
                exchange.getResponseHeaders().add("Location", "http://127.0.0.1:1/elsewhere");
            }
            exchange.sendResponseHeaders(code, -1);
            exchange.close();
        });
        server.start();
        return server.getAddress().getPort();
    }

    private interface StatusForNonce {
        int forNonce(String nonce);
    }
}
