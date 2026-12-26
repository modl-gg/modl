package gg.modl.backend.log.repository;

import gg.modl.backend.retention.repository.AgeRetainedRecords;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface CommandLogRepository extends AgeRetainedRecords {
    void insertAll(List<CommandLogRow> rows);

    List<CommandLogRow> findRecentByPlayer(String playerId, int limit);

    List<CommandLogRow> findStoredBetween(Collection<String> playerIds, Instant from, Instant to);
}
