package gg.modl.backend.log.repository;

import gg.modl.backend.retention.repository.AgeRetainedRecords;
import java.util.List;

public interface VoiceLogRepository extends AgeRetainedRecords {
    void insertAll(List<VoiceLogRow> rows);

    List<VoiceLogRow> findRecentByPlayer(String playerId, int limit);
}
