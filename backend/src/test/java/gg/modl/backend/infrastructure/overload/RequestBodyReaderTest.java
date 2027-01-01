package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class RequestBodyReaderTest {
    private static final BodyLimit LIMIT = new BodyLimit(100_000, 1_000);

    private final AtomicLong nanos = new AtomicLong();
    private final RequestBodyReader reader = new RequestBodyReader(nanos::get);
    private final MemoryBudget budget = new MemoryBudget(MemoryBudget.SMALLEST);

    @Test
    void theWholeBodyIsReadUnchanged() throws IOException {
        byte[] sent = new byte[(int) LIMIT.maxBytes()];
        for (int index = 0; index < sent.length; index++) {
            sent[index] = (byte) index;
        }

        assertThat(read(new ByteArrayInputStream(sent)).readAllBytes()).isEqualTo(sent);
    }

    @Test
    void aBodyWithoutALengthIsCutOffAtTheLimit() {
        InputStream endless = new InputStream() {
            @Override
            public int read() {
                return 'a';
            }
        };

        assertRefused(endless, HttpStatus.CONTENT_TOO_LARGE);
    }

    @Test
    void trickledBytesDoNotMoveTheDeadline() {
        InputStream trickle = new InputStream() {
            @Override
            public int read() {
                nanos.addAndGet(Duration.ofSeconds(1).toNanos());
                return 'a';
            }

            @Override
            public int read(byte[] target, int offset, int length) {
                target[offset] = (byte) read();
                return 1;
            }
        };

        assertRefused(trickle, HttpStatus.REQUEST_TIMEOUT);
        assertThat(Duration.ofNanos(nanos.get())).isLessThan(RequestBodyReader.HEAD_START.plusSeconds(2));
    }

    @Test
    void aLargeBodyThroughASlowLinkArrives() throws IOException {
        byte[] sent = new byte[4 * 1024 * 1024];
        long nanosPerByte = Duration.ofSeconds(1).toNanos() / (40 * 1024);
        InputStream slow = new ByteArrayInputStream(sent) {
            @Override
            public synchronized int read(byte[] target, int offset, int length) {
                int read = super.read(target, offset, length);
                nanos.addAndGet(Math.max(0, read) * nanosPerByte);
                return read;
            }
        };

        BufferedBody body = reader.read(slow, new BodyLimit(sent.length, 1), budget.lease(RequestLane.PANEL));

        assertThat(body.readAllBytes()).hasSize(sent.length);
    }

    @Test
    void waitingForServerMemoryDoesNotUseUpTheTimeOfTheSender() throws Exception {
        MemoryLease other = budget.lease(RequestLane.PANEL);
        other.reserveRegardless(budget.shareOf(RequestLane.PANEL));
        Thread reading = Thread.currentThread();
        Thread freeing = Thread.ofPlatform().daemon().start(() -> {
            while (reading.getState() != Thread.State.TIMED_WAITING) {
                Thread.onSpinWait();
            }
            nanos.addAndGet(RequestBodyReader.HEAD_START.multipliedBy(3).toNanos());
            other.close();
        });

        BufferedBody body = read(new ByteArrayInputStream(new byte[(int) LIMIT.maxBytes()]));

        assertThat(body.readAllBytes()).hasSize((int) LIMIT.maxBytes());
        freeing.join();
    }

    @Test
    void aBodyThatStopsArrivingIsRefused() {
        InputStream stalled = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException(new SocketTimeoutException());
            }

            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                throw new IOException(new SocketTimeoutException());
            }
        };

        assertRefused(stalled, HttpStatus.REQUEST_TIMEOUT);
    }

    @Test
    void onlyReceivedBytesAreCounted() throws IOException {
        try (MemoryLease lease = budget.lease(RequestLane.PUBLIC)) {
            reader.read(new ByteArrayInputStream(new byte[10]), LIMIT, lease);

            assertThat(budget.used()).isEqualTo(ByteChunks.SMALLEST_CHUNK);
        }
        assertThat(budget.used()).isZero();
    }

    private BufferedBody read(InputStream source) throws IOException {
        return reader.read(source, LIMIT, budget.lease(RequestLane.PANEL));
    }

    private void assertRefused(InputStream source, HttpStatus status) {
        assertThatThrownBy(() -> read(source)).isInstanceOfSatisfying(RequestBodyRefusedException.class,
            refusal -> assertThat(refusal.status()).isEqualTo(status));
    }
}
