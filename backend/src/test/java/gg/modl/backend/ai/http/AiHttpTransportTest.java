package gg.modl.backend.ai.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpHandler;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import gg.modl.backend.screening.settings.ScreenUsageLimits;
import gg.modl.backend.transcription.settings.LiveTranscriptionLimits;
import gg.modl.backend.transcription.settings.TranscriptionUsageLimits;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;
import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.apache.hc.core5.util.Timeout;
import org.junit.jupiter.api.Test;

class AiHttpTransportTest {
    private static final Duration GENEROUS = Duration.ofSeconds(20);

    @Test
    void redirectsAreReportedAndNeverFollowed() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/redirect", exchange -> {
                exchange.getResponseHeaders().set("Location", "/target");
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
            }).json("/target", 200, "{}");

            AiHttpResponse response = transport().exchange(get(server, "/redirect", 1024), AiDeadline.after(GENEROUS));

            assertThat(response.status()).isEqualTo(302);
            assertThat(server.requests()).extracting(LocalAiServer.Recorded::uri).extracting(URI::getPath).containsExactly("/redirect");
        }
    }

    @Test
    void failuresAreNotRetried() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/fail", 503, "{}");

            assertThat(transport().exchange(get(server, "/fail", 1024), AiDeadline.after(GENEROUS)).status()).isEqualTo(503);
            assertThat(server.requests()).hasSize(1);
        }
    }

    @Test
    void theLimitAppliesAfterDecompression() throws Exception {
        byte[] compressed = gzip("{\"padding\":\"" + "a".repeat(64 * 1024) + "\"}");
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/big", exchange -> {
                exchange.getResponseHeaders().set("Content-Encoding", "gzip");
                exchange.sendResponseHeaders(200, compressed.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(compressed);
                }
            });

            assertThat(compressed.length).isLessThan(4096);
            assertThatThrownBy(() -> transport().exchange(get(server, "/big", 4096), AiDeadline.after(GENEROUS)))
                .isInstanceOfSatisfying(AiTransportException.class,
                    failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.RESPONSE_TOO_LARGE));
        }
    }

    @Test
    void errorBodiesAreCappedSeparately() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/error", 400, "{\"error\":\"" + "e".repeat(AiHttpTransport.ERROR_BODY_LIMIT) + "\"}");

            assertThatThrownBy(() -> transport().exchange(get(server, "/error", 1024 * 1024), AiDeadline.after(GENEROUS)))
                .isInstanceOfSatisfying(AiTransportException.class,
                    failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.RESPONSE_TOO_LARGE));
        }
    }

    @Test
    void theDeadlineCutsATrickledBody() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/slow", exchange -> {
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream output = exchange.getResponseBody()) {
                    for (int beat = 0; beat < 200; beat++) {
                        output.write(' ');
                        output.flush();
                        Thread.sleep(100);
                    }
                } catch (InterruptedException | IOException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
            long started = System.nanoTime();

            assertThatThrownBy(() -> transport().exchange(get(server, "/slow", 1024 * 1024), AiDeadline.after(Duration.ofSeconds(1))))
                .isInstanceOfSatisfying(AiTransportException.class, failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.TIMEOUT));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
        }
    }

    @Test
    void theResolverIsConsultedAndItsAnswerIsUsed() throws Exception {
        List<String> lookups = new CopyOnWriteArrayList<>();
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/ok", 200, "{\"ok\":true}");
            AiHttpTransport transport = new AiHttpTransport(new AiAddressPolicy(), host -> {
                lookups.add(host);
                return new InetAddress[] {InetAddress.getLoopbackAddress()};
            });
            URI named = URI.create("http://ai.test:" + server.baseUrl().getPort() + "/ok");

            AiHttpResponse response = transport.exchange(AiHttpRequest.get(named, Map.of(), 1024), AiDeadline.after(GENEROUS));

            assertThat(response.status()).isEqualTo(200);
            assertThat(lookups).contains("ai.test");
        }
    }

    @Test
    void aHostThatResolvesToABlockedAddressIsRefused() {
        AiHttpTransport transport = new AiHttpTransport(new AiAddressPolicy(),
            host -> new InetAddress[] {InetAddress.getByName("93.184.215.14"), InetAddress.getByName("169.254.169.254")});

        assertThatThrownBy(() -> transport.exchange(AiHttpRequest.get(URI.create("https://rebind.test/v1/models"), Map.of(), 1024),
            AiDeadline.after(GENEROUS)))
            .isInstanceOfSatisfying(AiTransportException.class,
                failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.BLOCKED_ADDRESS));
    }

    @Test
    void plainHttpToAPublicAnswerIsRefused() {
        AiHttpTransport transport = new AiHttpTransport(new AiAddressPolicy(),
            host -> new InetAddress[] {InetAddress.getByName("8.8.8.8")});

        assertThatThrownBy(() -> transport.exchange(AiHttpRequest.get(URI.create("http://public.test/v1"), Map.of(), 1024),
            AiDeadline.after(GENEROUS)))
            .isInstanceOfSatisfying(AiTransportException.class,
                failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.BLOCKED_ADDRESS));
    }

    @Test
    void aMultipartBodyIsStreamedWithItsFileAndFields() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/upload", 200, "{\"text\":\"ok\"}");
            byte[] audio = {'O', 'g', 'g', 'S', 0, 1, 2, (byte) 0xFF};
            AiRequestBody body = new AiRequestBody.MultipartBody(List.of(
                new AiRequestBody.FilePart("file", "clip.ogg", "audio/ogg", AiRequestBody.BinaryContent.of(audio)),
                new AiRequestBody.TextPart("model", "whisper-1")));

            AiHttpResponse response = transport().exchange(AiHttpRequest.post(URI.create(server.baseUrl() + "/upload"), Map.of(),
                body, 1024), AiDeadline.after(GENEROUS));

            assertThat(response.status()).isEqualTo(200);
            LocalAiServer.Recorded recorded = server.requests().getFirst();
            assertThat(recorded.header("Content-Type")).startsWith("multipart/form-data; boundary=");
            assertThat(recorded.body()).contains("name=\"file\"; filename=\"clip.ogg\"").contains("Content-Type: audio/ogg")
                .contains("name=\"model\"").contains("whisper-1");
            assertThat(indexOf(recorded.raw(), audio)).isNotNegative();
        }
    }

    @Test
    void aBinaryBodyIsSentAsItsOwnContentType() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/listen", 200, "{}");
            byte[] audio = {1, 2, 3, 4, 5};

            transport().exchange(AiHttpRequest.post(URI.create(server.baseUrl() + "/listen"), Map.of(),
                new AiRequestBody.BinaryBody("audio/ogg", AiRequestBody.BinaryContent.of(audio)), 1024),
                AiDeadline.after(GENEROUS));

            LocalAiServer.Recorded recorded = server.requests().getFirst();
            assertThat(recorded.header("Content-Type")).isEqualTo("audio/ogg");
            assertThat(recorded.raw()).isEqualTo(audio);
        }
    }

    @Test
    void theScopeOfTheConnectedAddressIsReportedAndRemembered() throws Exception {
        AiConnectScopes scopes = new AiConnectScopes();
        try (LocalAiServer server = LocalAiServer.start()) {
            server.json("/ok", 200, "{}");
            URI target = URI.create(server.baseUrl() + "/ok");

            AiHttpResponse response = new AiHttpTransport(new AiAddressPolicy(), scopes)
                .exchange(AiHttpRequest.get(target, Map.of(), 1024), AiDeadline.after(GENEROUS));

            assertThat(response.resolvedScope()).isEqualTo(AiResolvedScope.LOCAL);
            assertThat(scopes.latest(URI.create(server.baseUrl() + "/v1"))).contains(AiResolvedScope.LOCAL);
        }
    }

    @Test
    void publicAddressesHaveThePublicScope() throws Exception {
        assertThat(AiResolvedScope.of(InetAddress.getByName("8.8.8.8"))).isEqualTo(AiResolvedScope.PUBLIC);
        assertThat(AiResolvedScope.of(InetAddress.getByName("10.1.2.3"))).isEqualTo(AiResolvedScope.LOCAL);
        assertThat(AiResolvedScope.of(InetAddress.getByAddress(new byte[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}))).isEqualTo(AiResolvedScope.LOCAL);
    }

    @Test
    void anAnswerThatIsLateButInsideTheDeadlineSucceeds() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/thinking", answerAfter(Duration.ofMillis(600)));

            AiHttpResponse response = transport().exchange(get(server, "/thinking", 1024), AiDeadline.after(GENEROUS));

            assertThat(response.status()).isEqualTo(200);
        }
    }

    @Test
    void theResponseTimeoutIsTheRemainingDeadline() {
        AtomicLong nanoTime = new AtomicLong();
        AiDeadline deadline = AiDeadline.after(Duration.ofSeconds(120), nanoTime::get);
        nanoTime.addAndGet(Duration.ofSeconds(20).toNanos());

        assertThat(AiHttpTransport.within(deadline).getResponseTimeout()).isEqualTo(Timeout.ofMilliseconds(100_000));

        nanoTime.addAndGet(Duration.ofSeconds(100).minusNanos(1).toNanos());

        assertThat(AiHttpTransport.within(deadline).getResponseTimeout()).isEqualTo(Timeout.ofMilliseconds(1));
    }

    @Test
    void anAnswerAfterTheDeadlineIsATimeout() throws Exception {
        try (LocalAiServer server = LocalAiServer.start()) {
            server.on("/silent", answerAfter(Duration.ofSeconds(5)));

            assertThatThrownBy(() -> transport().exchange(get(server, "/silent", 1024), AiDeadline.after(Duration.ofMillis(500))))
                .isInstanceOfSatisfying(AiTransportException.class, failure -> assertThat(failure.kind()).isEqualTo(AiFailureKind.TIMEOUT));
        }
    }

    @Test
    void thePoolHoldsEveryCallTheLimitsAllowAtOnce() {
        assertThat(AiUsageLimits.MAX_CONCURRENT_CALLS + ScreenUsageLimits.MAX_CONCURRENT_CALLS + LiveUsageLimits.MAX_CONCURRENT_CALLS
            + TranscriptionUsageLimits.MAX_CONCURRENT_CALLS + LiveTranscriptionLimits.MAX_CONCURRENT_CALLS)
            .isLessThanOrEqualTo(AiHttpTransport.MAX_CONNECTIONS);
    }

    @Test
    void asManyCallsAsTheHighestLimitRunAtOnceOnOneServer() throws Exception {
        int calls = AiUsageLimits.MAX_CONCURRENT_CALLS;
        CountDownLatch arrived = new CountDownLatch(calls);
        try (LocalAiServer server = LocalAiServer.start(); ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor()) {
            server.on("/slow", exchange -> {
                arrived.countDown();
                await(arrived);
                LocalAiServer.respond(exchange, 200, "{}");
            });
            AiHttpTransport transport = transport();
            List<Future<Integer>> answers = new ArrayList<>();
            for (int call = 0; call < calls; call++) {
                answers.add(callers.submit(() -> transport.exchange(get(server, "/slow", 1024), AiDeadline.after(GENEROUS)).status()));
            }

            for (Future<Integer> answer : answers) {
                assertThat(answer.get(20, TimeUnit.SECONDS)).isEqualTo(200);
            }
        }
    }

    @Test
    void waitingTooLongForAConnectionIsBusy() {
        assertThat(AiHttpTransport.classify(new ConnectionRequestTimeoutException("no free connection"))).isEqualTo(AiFailureKind.BUSY);
        assertThat(AiHttpTransport.classify(new SocketTimeoutException("no answer"))).isEqualTo(AiFailureKind.TIMEOUT);
    }

    private static HttpHandler answerAfter(Duration delay) {
        return exchange -> {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            LocalAiServer.respond(exchange, 200, "{}");
        };
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(15, TimeUnit.SECONDS);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        for (int start = 0; start + needle.length <= haystack.length; start++) {
            boolean match = true;
            for (int offset = 0; offset < needle.length && match; offset++) {
                match = haystack[start + offset] == needle[offset];
            }
            if (match) {
                return start;
            }
        }
        return -1;
    }

    private static AiHttpTransport transport() {
        return new AiHttpTransport(new AiAddressPolicy(), new AiConnectScopes());
    }

    private static AiHttpRequest get(LocalAiServer server, String path, int limit) {
        return AiHttpRequest.get(URI.create(server.baseUrl() + path), Map.of(), limit);
    }

    private static byte[] gzip(String text) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }
}
