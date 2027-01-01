package gg.modl.backend.infrastructure.overload;

import jakarta.servlet.ServletOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.function.LongSupplier;
import org.apache.coyote.CloseNowException;

final class SlowReaderLimit {
    static final Duration DELIVERY_TIME = Duration.ofSeconds(60);
    private static final int SLICE_BYTES = 8 * 1024;

    private final LongSupplier nanoClock;

    SlowReaderLimit(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    void write(ByteChunks bytes, ServletOutputStream target) throws IOException {
        long deadline = nanoClock.getAsLong() + DELIVERY_TIME.toNanos();
        for (int index = 0; index < bytes.count(); index++) {
            int length = bytes.lengthOf(index);
            for (int offset = 0; offset < length; offset += SLICE_BYTES) {
                if (nanoClock.getAsLong() - deadline > 0) {
                    throw new CloseNowException("The client did not read the answer in time");
                }
                target.write(bytes.chunk(index), offset, Math.min(SLICE_BYTES, length - offset));
            }
        }
        target.flush();
    }
}
