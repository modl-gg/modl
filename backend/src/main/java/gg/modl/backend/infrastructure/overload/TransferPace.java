package gg.modl.backend.infrastructure.overload;

import java.time.Duration;
import java.util.function.LongSupplier;
import org.apache.coyote.CloseNowException;

final class TransferPace {
    static final Duration HEAD_START = Duration.ofSeconds(30);
    static final long SLOWEST_BYTES_PER_SECOND = 8L * 1024;

    private final LongSupplier nanoClock;
    private long waited;
    private long moved;

    TransferPace(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    long now() {
        return nanoClock.getAsLong();
    }

    void moved(int bytes, long since) throws CloseNowException {
        waited += now() - since;
        moved += Math.max(0, bytes);
        Duration allowed = HEAD_START.plusSeconds(moved / SLOWEST_BYTES_PER_SECOND);
        if (waited > allowed.toNanos()) {
            throw new CloseNowException("The client moved this file too slowly");
        }
    }
}
