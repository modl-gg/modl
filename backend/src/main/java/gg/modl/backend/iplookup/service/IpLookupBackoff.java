package gg.modl.backend.iplookup.service;

import gg.modl.backend.iplookup.model.IpLookupAccess;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IpLookupBackoff {
    static final Duration AFTER_REFUSAL = Duration.ofHours(1);
    static final Duration AFTER_FAILURE = Duration.ofMinutes(5);

    private final Clock clock;
    private final Map<IpLookupAccess, Pauses> pauses = new ConcurrentHashMap<>();

    public boolean allows(IpLookupAccess access) {
        Pauses current = pauses.get(access);
        if (current == null) {
            return true;
        }
        if (current.anyActiveAt(clock.instant())) {
            return false;
        }
        pauses.remove(access, current);
        return true;
    }

    public boolean pauseAfterRefusal(IpLookupAccess access) {
        Instant now = clock.instant();
        return pause(access, PauseKind.REFUSAL, now.plus(AFTER_REFUSAL), now);
    }

    public void pauseAfterFailure(IpLookupAccess access) {
        Instant now = clock.instant();
        pause(access, PauseKind.FAILURE, now.plus(AFTER_FAILURE), now);
    }

    public boolean pauseUntilNextDay(IpLookupAccess access) {
        Instant now = clock.instant();
        Instant nextDay = now.atZone(ZoneOffset.UTC).toLocalDate().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return pause(access, PauseKind.DAILY_LIMIT, nextDay, now);
    }

    public void clear(IpLookupAccess access) {
        pauses.remove(access);
    }

    private boolean pause(IpLookupAccess access, PauseKind kind, Instant until, Instant now) {
        AtomicBoolean announce = new AtomicBoolean();
        pauses.compute(access, (key, current) -> {
            Pauses existing = current == null ? Pauses.NONE : current;
            announce.set(!existing.activeAt(kind, now));
            return existing.extendedTo(kind, until, now);
        });
        return announce.get();
    }

    private enum PauseKind {
        FAILURE,
        REFUSAL,
        DAILY_LIMIT
    }

    private record Pauses(Map<PauseKind, Instant> until) {
        static final Pauses NONE = new Pauses(Map.of());

        Pauses {
            until = Map.copyOf(until);
        }

        boolean anyActiveAt(Instant now) {
            return until.values().stream().anyMatch(now::isBefore);
        }

        boolean activeAt(PauseKind kind, Instant now) {
            Instant end = until.get(kind);
            return end != null && now.isBefore(end);
        }

        Pauses extendedTo(PauseKind kind, Instant end, Instant now) {
            Map<PauseKind, Instant> next = new EnumMap<>(PauseKind.class);
            until.forEach((pausedKind, pausedUntil) -> {
                if (now.isBefore(pausedUntil)) {
                    next.put(pausedKind, pausedUntil);
                }
            });
            next.merge(kind, end, (current, requested) -> current.isAfter(requested) ? current : requested);
            return new Pauses(next);
        }
    }
}
