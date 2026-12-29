package gg.modl.backend.database.failure;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

public final class DiskFullNotice {
    public static final String MESSAGE = "The disk that holds the modl database is full, so modl cannot save changes. "
        + "Free some disk space; modl saves again once there is room.";
    static final Duration NOTICE_INTERVAL = Duration.ofHours(1);

    private final OperatorNotice notice;
    private final Clock clock;
    private final AtomicReference<@Nullable Instant> lastNotice = new AtomicReference<>();

    public DiskFullNotice(OperatorNotice notice, Clock clock) {
        this.notice = notice;
        this.clock = clock;
    }

    public void report() {
        Instant now = clock.instant();
        Instant last = lastNotice.get();
        if (last != null && now.isBefore(last.plus(NOTICE_INTERVAL))) {
            return;
        }
        if (lastNotice.compareAndSet(last, now)) {
            notice.publish(MESSAGE);
        }
    }
}
