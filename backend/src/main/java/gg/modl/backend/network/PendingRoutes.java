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

final class PendingRoutes {
    private final Clock clock;
    private final Duration timeout;
    private final int perRequester;
    private final Map<String, Route> byRequestId = new LinkedHashMap<>();
    private final Map<String, Integer> countByRequester = new HashMap<>();

    PendingRoutes(Clock clock, Duration timeout, int perRequester) {
        this.clock = clock;
        this.timeout = timeout;
        this.perRequester = perRequester;
    }

    synchronized boolean track(String requestId, String requesterConnectionId, String responderConnectionId) {
        if (byRequestId.containsKey(requestId) || countByRequester.getOrDefault(requesterConnectionId, 0) >= perRequester) {
            return false;
        }
        byRequestId.put(requestId, new Route(requestId, requesterConnectionId, responderConnectionId, clock.instant().plus(timeout)));
        countByRequester.merge(requesterConnectionId, 1, Integer::sum);
        return true;
    }

    synchronized Optional<Route> answered(String requestId, String responderConnectionId) {
        Route route = byRequestId.get(requestId);
        if (route == null || !route.responderConnectionId().equals(responderConnectionId)) {
            return Optional.empty();
        }
        byRequestId.remove(requestId);
        release(route);
        return Optional.of(route);
    }

    synchronized List<Route> responderClosed(String responderConnectionId) {
        return removeWhere(route -> route.responderConnectionId().equals(responderConnectionId));
    }

    synchronized void requesterClosed(String requesterConnectionId) {
        removeWhere(route -> route.requesterConnectionId().equals(requesterConnectionId));
    }

    synchronized List<Route> expire() {
        Instant now = clock.instant();
        return removeWhere(route -> !route.expiresAt().isAfter(now));
    }

    private List<Route> removeWhere(Predicate<Route> condition) {
        List<Route> removed = new ArrayList<>();
        for (Iterator<Route> iterator = byRequestId.values().iterator(); iterator.hasNext(); ) {
            Route route = iterator.next();
            if (condition.test(route)) {
                iterator.remove();
                release(route);
                removed.add(route);
            }
        }
        return removed;
    }

    private void release(Route route) {
        countByRequester.computeIfPresent(route.requesterConnectionId(), (owner, count) -> count > 1 ? count - 1 : null);
    }

    record Route(String requestId, String requesterConnectionId, String responderConnectionId, Instant expiresAt) {
    }
}
