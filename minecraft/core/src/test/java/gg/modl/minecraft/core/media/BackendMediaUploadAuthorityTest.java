package gg.modl.minecraft.core.media;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gg.modl.minecraft.core.support.TestConnections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendMediaUploadAuthorityTest {
    private static final MediaUploadGrant GRANT = new MediaUploadGrant("clip-1", "/storage", null, null);

    private final Deque<Answer> answers = new ConcurrentLinkedDeque<>();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicBoolean abandoned = new AtomicBoolean();
    private final AtomicLong now = new AtomicLong();
    private final List<Long> pauses = new ArrayList<>();
    private HttpServer backend;

    @BeforeEach
    void startBackend() throws IOException {
        backend = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        backend.createContext("/", this::answer);
        backend.start();
    }

    @AfterEach
    void stopBackend() {
        backend.stop(0);
    }

    @Test
    void theAdvisedDelayIsUsedWithinItsBounds() {
        assertEquals(5_000L, BackendMediaUploadAuthority.retryAfterMs("5"));
        assertEquals(1_000L, BackendMediaUploadAuthority.retryAfterMs("0"));
        assertEquals(30_000L, BackendMediaUploadAuthority.retryAfterMs("3600"));
    }

    @Test
    void aMissingOrUnreadableDelayWaitsTheDefault() {
        assertEquals(5_000L, BackendMediaUploadAuthority.retryAfterMs(null));
        assertEquals(5_000L, BackendMediaUploadAuthority.retryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT"));
    }

    @Test
    void aConfirmIsTriedAgainAfterEveryTemporaryAnswer() throws IOException {
        answer(502, null);
        answer(504, null);
        answer(500, null);
        answer(429, "7");
        answer(200, null);

        authority().confirmUpload(GRANT);

        assertEquals(5, requests.get());
        assertEquals(List.of(5_000L, 5_000L, 5_000L, 7_000L), pauses);
    }

    @Test
    void aRefusedConfirmIsFinal() {
        for (int status : new int[] {400, 409}) {
            requests.set(0);
            answer(status, null);

            IOException refused = assertThrows(IOException.class, () -> authority().confirmUpload(GRANT));

            assertEquals("Confirm upload failed (HTTP " + status + ") for clip clip-1: answer " + status, refused.getMessage());
            assertEquals(1, requests.get());
        }
        assertTrue(pauses.isEmpty());
    }

    @Test
    void aGrantIsAskedForAgainWhileTheBackendIsBusy() throws IOException {
        answer(503, "2");
        answer(200, null);

        assertEquals(new MediaUploadGrant("answer 200", "/storage", null, null), authority().requestUpload("request"));

        assertEquals(List.of(2_000L), pauses);
    }

    @Test
    void aGrantThatStaysBusyFailsWithinHalfAMinuteAndNamesTheAnswer() {
        for (int answer = 0; answer < 10; answer++) answer(503, null);

        IOException failure = assertThrows(IOException.class, () -> authority().requestUpload("request"));

        assertEquals(30_000L, pauses.stream().mapToLong(Long::longValue).sum());
        assertEquals("Init upload for a clip was still busy or unreachable after 30 seconds: Init upload failed (HTTP 503): answer 503",
                failure.getMessage());
    }

    @Test
    void anInterruptEndsTheWait() {
        answer(503, null);
        BackendMediaUploadAuthority<String> interrupted = authority(millis -> {
            throw new InterruptedException();
        });

        assertThrows(InterruptedIOException.class, () -> interrupted.confirmUpload(GRANT));

        assertTrue(Thread.interrupted());
        assertEquals(1, requests.get());
    }

    @Test
    void anAbandonedUploadIsNotTriedAgain() {
        answer(503, null);
        answer(200, null);
        BackendMediaUploadAuthority<String> stopping = authority(millis -> abandoned.set(true));

        assertThrows(InterruptedIOException.class, () -> stopping.confirmUpload(GRANT));

        assertEquals(1, requests.get());
    }

    private BackendMediaUploadAuthority<String> authority() {
        return authority(millis -> {
            pauses.add(millis);
            now.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis));
        });
    }

    private BackendMediaUploadAuthority<String> authority(BackendMediaUploadAuthority.Pause pause) {
        String url = "http://127.0.0.1:" + backend.getAddress().getPort();
        return new BackendMediaUploadAuthority<>(TestConnections.to(url, "key"), new ClipKind(), abandoned::get, now::get, pause);
    }

    private void answer(int status, String retryAfter) {
        answers.add(new Answer(status, retryAfter));
    }

    private void answer(HttpExchange exchange) throws IOException {
        requests.incrementAndGet();
        exchange.getRequestBody().readAllBytes();
        Answer answer = answers.remove();
        if (answer.retryAfter != null) exchange.getResponseHeaders().set("Retry-After", answer.retryAfter);
        byte[] body = ("answer " + answer.status).getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answer.status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private static final class Answer {
        private final int status;
        private final String retryAfter;

        private Answer(int status, String retryAfter) {
            this.status = status;
            this.retryAfter = retryAfter;
        }
    }

    private static final class ClipKind implements MediaUploadKind<String> {
        @Override
        public String label() {
            return "clip";
        }

        @Override
        public String initPath() {
            return "/init";
        }

        @Override
        public String confirmPath(String mediaId) {
            return "/confirm/" + mediaId;
        }

        @Override
        public String contentType() {
            return "text/plain";
        }

        @Override
        public byte[] encode(String request) {
            return request.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public MediaUploadGrant parseGrant(byte[] body) {
            return new MediaUploadGrant(new String(body, StandardCharsets.UTF_8), "/storage", null, Map.of());
        }
    }
}
