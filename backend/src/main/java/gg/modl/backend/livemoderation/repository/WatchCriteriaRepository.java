package gg.modl.backend.livemoderation.repository;

import java.time.Instant;
import java.util.List;

public interface WatchCriteriaRepository {
    List<String> findRepeatedlyReported(Instant since, int minimumReporters, int limit);

    List<String> findRecentlyMuted(Instant endedSince, Instant now, int limit);

    List<String> findNewPlayers(Instant firstJoinedSince, int limit);
}
