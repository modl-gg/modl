package gg.modl.backend.network;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class StatWipeDeliveries {
    private final Clock clock;
    private final Map<String, Delivery> byPunishmentId = new LinkedHashMap<>();

    public StatWipeDeliveries(Clock clock) {
        this.clock = clock;
    }

    synchronized void delivered(String punishmentId, Collection<String> serverNames) {
        forgetExpired();
        byPunishmentId.remove(punishmentId);
        Set<String> outstanding = new HashSet<>();
        serverNames.forEach(name -> outstanding.add(keyOf(name)));
        if (outstanding.isEmpty()) {
            return;
        }
        byPunishmentId.put(punishmentId,
            new Delivery(outstanding, clock.instant().plus(NetworkLimits.STAT_WIPE_DELIVERY_RETAINED)));
        Iterator<String> eldest = byPunishmentId.keySet().iterator();
        while (byPunishmentId.size() > NetworkLimits.TRACKED_STAT_WIPE_DELIVERIES) {
            eldest.next();
            eldest.remove();
        }
    }

    public synchronized boolean settledBy(String punishmentId, @Nullable String serverName) {
        forgetExpired();
        Delivery delivery = byPunishmentId.get(punishmentId);
        if (delivery == null) {
            return true;
        }
        delivery.outstanding().remove(keyOf(serverName));
        if (!delivery.outstanding().isEmpty()) {
            return false;
        }
        byPunishmentId.remove(punishmentId);
        return true;
    }

    private void forgetExpired() {
        Instant now = clock.instant();
        Iterator<Delivery> oldestFirst = byPunishmentId.values().iterator();
        while (oldestFirst.hasNext()) {
            if (oldestFirst.next().expiresAt().isAfter(now)) {
                return;
            }
            oldestFirst.remove();
        }
    }

    private static String keyOf(@Nullable String serverName) {
        return serverName == null ? "" : serverName.toLowerCase(Locale.ROOT);
    }

    private record Delivery(Set<String> outstanding, Instant expiresAt) {
    }
}
