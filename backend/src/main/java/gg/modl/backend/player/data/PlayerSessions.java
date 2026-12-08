package gg.modl.backend.player.data;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public final class PlayerSessions {
    private static final Duration LONGEST = Duration.ofDays(366);

    private PlayerSessions() {
    }

    public static long countedSeconds(Duration session) {
        if (session.isNegative()) {
            return 0L;
        }
        return (session.compareTo(LONGEST) > 0 ? LONGEST : session).toSeconds();
    }

    public static long playedSeconds(@Nullable Instant loggedInAt, @Nullable Instant loggedOutAt, Instant at) {
        Instant from = countedFrom(loggedInAt, loggedOutAt);
        return from == null ? 0L : countedSeconds(Duration.between(from, at));
    }

    @Nullable
    public static Instant countedFrom(@Nullable Instant loggedInAt, @Nullable Instant loggedOutAt) {
        if (loggedInAt == null) {
            return null;
        }
        return loggedOutAt != null && loggedOutAt.isAfter(loggedInAt) ? loggedOutAt : loggedInAt;
    }
}
