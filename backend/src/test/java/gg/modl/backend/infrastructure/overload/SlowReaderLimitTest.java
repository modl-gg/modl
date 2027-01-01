package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SlowReaderLimitTest {
    private static final int BYTES = 100_000;

    private final AtomicLong nanos = new AtomicLong();
    private final ByteArrayOutputStream received = new ByteArrayOutputStream();
    private final SlowReaderLimit limit = new SlowReaderLimit(nanos::get);

    @Test
    void aReaderInTimeGetsEverything() throws IOException {
        limit.write(answer(), readerThatTakes(Duration.ofSeconds(1)));

        assertThat(received.size()).isEqualTo(BYTES);
    }

    @Test
    void aReaderThatTakesForeverIsCutOff() {
        ServletOutputStream reader = readerThatTakes(Duration.ofSeconds(25));

        assertThatThrownBy(() -> limit.write(answer(), reader)).isInstanceOf(IOException.class);
        assertThat(Duration.ofNanos(nanos.get())).isLessThan(SlowReaderLimit.DELIVERY_TIME.plusSeconds(26));
    }

    private static ByteChunks answer() {
        ByteChunks bytes = new ByteChunks();
        byte[] content = new byte[BYTES];
        int copied = 0;
        while (copied < BYTES) {
            int room = bytes.missingRoom();
            if (room > 0) {
                bytes.addRoom(room);
            }
            copied += bytes.copyFrom(content, copied, BYTES - copied);
        }
        return bytes;
    }

    private ServletOutputStream readerThatTakes(Duration perWrite) {
        return new ServletOutputStream() {
            @Override
            public void write(int value) {
                received.write(value);
            }

            @Override
            public void write(byte[] source, int offset, int length) {
                nanos.addAndGet(perWrite.toNanos());
                received.write(source, offset, length);
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setWriteListener(WriteListener listener) {
                throw new IllegalStateException("not used");
            }
        };
    }
}
