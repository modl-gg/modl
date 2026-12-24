package gg.modl.backend.livemoderation.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface LiveWatchRepository {
    void put(LiveWatchRow row);

    boolean remove(String playerId);

    boolean exists(String playerId, Instant now);

    Optional<LiveWatchRow> find(String playerId);

    int countActive(Instant now);

    List<LiveWatchRow> findActive(Instant now, int limit);

    int countAddsSince(String staffKey, Instant since);

    void recordAdd(String staffKey, Instant at, Instant expiresAt);
}
