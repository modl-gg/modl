package gg.modl.backend.network;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

final class PendingRequests<T> {
    private final Clock clock;
    private final Duration timeout;
    private final int perOwner;
    private final Map<String, Entry<T>> byRequestId = new LinkedHashMap<>();
    private final Map<String, Integer> countByOwner = new HashMap<>();

    PendingRequests(Clock clock, Duration timeout, int perOwner) {
        this.clock = clock;
        this.timeout = timeout;
        this.perOwner = perOwner;
    }

    synchronized boolean track(String requestId, String owner, String responderConnectionId, T value) {
        if (byRequestId.containsKey(requestId) || countByOwner.getOrDefault(owner, 0) >= perOwner) {
            return false;
        }
        byRequestId.put(requestId, new Entry<>(requestId, owner, responderConnectionId, clock.instant().plus(timeout), value));
        countByOwner.merge(owner, 1, Integer::sum);
        return true;
    }

    synchronized Optional<Entry<T>> get(String requestId) {
        return Optional.ofNullable(byRequestId.get(requestId));
    }

    synchronized Optional<Entry<T>> complete(String requestId, String responderConnectionId) {
        Entry<T> entry = byRequestId.get(requestId);
        if (entry == null || !entry.responderConnectionId().equals(responderConnectionId)) {
            return Optional.empty();
        }
        byRequestId.remove(requestId);
        release(entry);
        return Optional.of(entry);
    }

    synchronized List<Entry<T>> responderClosed(String connectionId) {
        return removeWhere(entry -> entry.responderConnectionId().equals(connectionId));
    }

    synchronized void ownerClosed(String owner) {
        removeWhere(entry -> entry.owner().equals(owner));
    }

    synchronized List<Entry<T>> expire() {
        Instant now = clock.instant();
        return removeWhere(entry -> !entry.expiresAt().isAfter(now));
    }

    private List<Entry<T>> removeWhere(Predicate<Entry<T>> condition) {
        List<Entry<T>> removed = new ArrayList<>();
        for (Iterator<Entry<T>> iterator = byRequestId.values().iterator(); iterator.hasNext(); ) {
            Entry<T> entry = iterator.next();
            if (condition.test(entry)) {
                iterator.remove();
                release(entry);
                removed.add(entry);
            }
        }
        return removed;
    }

    private void release(Entry<T> entry) {
        countByOwner.computeIfPresent(entry.owner(), (owner, count) -> count > 1 ? count - 1 : null);
    }

    record Entry<T>(String requestId, String owner, String responderConnectionId, Instant expiresAt, T value) {
    }
}
