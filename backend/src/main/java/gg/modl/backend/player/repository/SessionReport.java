package gg.modl.backend.player.repository;

import java.time.Instant;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record SessionReport(Set<String> presentUuids, @Nullable String serverName, Instant settledBefore, Instant at) {
    public SessionReport {
        presentUuids = Set.copyOf(presentUuids);
    }
}
