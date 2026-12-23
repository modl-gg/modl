package gg.modl.backend.livemoderation.repository;

import gg.modl.backend.retention.repository.AgeRetainedRecords;
import java.time.Instant;
import java.util.Map;

public interface LiveOutcomeRepository extends AgeRetainedRecords {
    void insert(LiveOutcomeRow outcome);

    Map<String, OutcomeCounts> countsByTarget(String fingerprint, Instant since);
}
