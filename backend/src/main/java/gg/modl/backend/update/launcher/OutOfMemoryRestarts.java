package gg.modl.backend.update.launcher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

final class OutOfMemoryRestarts {
    static final int MOST = 3;
    static final Duration WINDOW = Duration.ofHours(1);
    static final Duration DELAY = Duration.ofSeconds(10);

    private final Clock clock;
    private final Deque<Instant> recent = new ArrayDeque<>();

    OutOfMemoryRestarts(Clock clock) {
        this.clock = clock;
    }

    boolean mayRestart() {
        Instant now = clock.instant();
        while (!recent.isEmpty() && !recent.getFirst().plus(WINDOW).isAfter(now)) {
            recent.removeFirst();
        }
        if (recent.size() >= MOST) {
            return false;
        }
        recent.addLast(now);
        return true;
    }
}
