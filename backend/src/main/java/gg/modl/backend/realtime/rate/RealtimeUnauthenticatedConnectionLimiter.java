package gg.modl.backend.realtime.rate;

import gg.modl.backend.infrastructure.web.ClientNetworks;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.transport.RealtimeUnauthenticatedSlot;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RealtimeUnauthenticatedConnectionLimiter {
    private final RealtimeProperties properties;
    private final Clock clock;
    private final Object lock = new Object();
    private final Map<String, Integer> perIpCounts = new HashMap<>();
    private final Map<RealtimeUnauthenticatedSlot, String> open = new LinkedHashMap<>();
    private final Deque<Upgrade> upgrades = new ArrayDeque<>();
    private int totalCount;

    public Admission tryAcquire(@Nullable String clientIp) {
        String ip = normalize(clientIp);
        RealtimeUnauthenticatedSlot yielding = null;
        synchronized (lock) {
            releaseAbandonedUpgrades();
            boolean networkIsFull = perIpCounts.getOrDefault(ip, 0) >= properties.getMaxUnauthenticatedConnectionsPerIp();
            if (networkIsFull || totalCount >= properties.getMaxUnauthenticatedConnections()) {
                yielding = releaseOldest(networkIsFull ? ip::equals : anyIp -> true);
                if (yielding == null) {
                    return networkIsFull ? Admission.REJECTED_PER_IP : Admission.REJECTED_GLOBAL;
                }
            }
            totalCount++;
            perIpCounts.merge(ip, 1, Integer::sum);
        }
        if (yielding != null) {
            yielding.giveWay();
        }
        return Admission.ADMITTED;
    }

    public void opened(RealtimeUnauthenticatedSlot slot, @Nullable String clientIp) {
        synchronized (lock) {
            open.put(slot, normalize(clientIp));
        }
    }

    private @Nullable RealtimeUnauthenticatedSlot releaseOldest(Predicate<String> network) {
        for (Map.Entry<RealtimeUnauthenticatedSlot, String> candidate : List.copyOf(open.entrySet())) {
            if (network.test(candidate.getValue()) && candidate.getKey().releaseOnce(this)) {
                return candidate.getKey();
            }
        }
        return null;
    }

    public void expectToOpen(RealtimeUnauthenticatedSlot slot) {
        synchronized (lock) {
            upgrades.addLast(new Upgrade(slot, clock.instant().plusSeconds(properties.getHandshakeTimeoutSeconds())));
        }
    }

    public void closed(RealtimeUnauthenticatedSlot slot) {
        synchronized (lock) {
            open.remove(slot);
        }
    }

    public void release(@Nullable String clientIp) {
        String ip = normalize(clientIp);
        synchronized (lock) {
            if (totalCount > 0) {
                totalCount--;
            }
            Integer current = perIpCounts.get(ip);
            if (current != null) {
                if (current <= 1) {
                    perIpCounts.remove(ip);
                } else {
                    perIpCounts.put(ip, current - 1);
                }
            }
        }
    }

    private void releaseAbandonedUpgrades() {
        Instant now = clock.instant();
        while (!upgrades.isEmpty() && !upgrades.getFirst().deadline().isAfter(now)) {
            upgrades.removeFirst().slot().releaseUnlessOpened(this);
        }
    }

    private static String normalize(@Nullable String clientIp) {
        return ClientNetworks.siteOf(ClientNetworks.keyOf(clientIp));
    }

    public enum Admission {
        ADMITTED,
        REJECTED_GLOBAL,
        REJECTED_PER_IP
    }

    private record Upgrade(RealtimeUnauthenticatedSlot slot, Instant deadline) {
    }
}
