package gg.modl.backend.log.repository;

import static gg.modl.backend.database.jooq.Tables.VOICE_LOGS;

import gg.modl.backend.database.jooq.tables.records.VoiceLogsRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import java.time.Instant;
import java.util.List;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
public class JooqVoiceLogRepository implements VoiceLogRepository {
    private final PlayerLogTable<VoiceLogsRecord, VoiceLogRow> table;

    public JooqVoiceLogRepository(DSLContext dsl, UnitOfWork unitOfWork) {
        this.table = new PlayerLogTable<>(dsl, unitOfWork, VOICE_LOGS.ID, VOICE_LOGS.PLAYER_ID, VOICE_LOGS.STARTED_AT,
            JooqVoiceLogRepository::toRecord, JooqVoiceLogRepository::toRow);
    }

    @Override
    public void insertAll(List<VoiceLogRow> rows) {
        table.insertAll(rows);
    }

    @Override
    public List<VoiceLogRow> findRecentByPlayer(String playerId, int limit) {
        return table.findRecentByPlayer(playerId, limit);
    }

    @Override
    public List<VoiceLogRow> findByPlayerAfter(String playerId, long afterId, int limit) {
        return table.findByPlayerAfter(playerId, afterId, limit);
    }

    @Override
    public int deleteByPlayer(String playerId, int limit) {
        return table.deleteByPlayer(playerId, limit);
    }

    @Override
    public long deleteOldestBatch(Instant createdBefore, int batchSize) {
        return table.deleteOldestBatch(createdBefore, batchSize);
    }

    private static VoiceLogsRecord toRecord(VoiceLogRow row) {
        VoiceLogsRecord record = new VoiceLogsRecord();
        record.setId(row.id());
        record.setPlayerId(TextLimits.require(VOICE_LOGS.PLAYER_ID, row.playerId()));
        record.setUsername(TextLimits.requireIfPresent(VOICE_LOGS.USERNAME, row.username()));
        record.setServerName(TextLimits.require(VOICE_LOGS.SERVER_NAME, row.serverName()));
        record.setKind(row.kind().name());
        record.setStartedAt(row.startedAt());
        record.setEndedAt(row.endedAt());
        record.setText(row.text());
        record.setSegmentClipId(TextLimits.requireIfPresent(VOICE_LOGS.SEGMENT_CLIP_ID, row.segmentClipId()));
        return record;
    }

    private static VoiceLogRow toRow(VoiceLogsRecord record) {
        return new VoiceLogRow(record.getId(), record.getPlayerId(), record.getUsername(), record.getServerName(),
            VoiceLogKind.valueOf(record.getKind()), record.getStartedAt(), record.getEndedAt(), record.getText(),
            record.getSegmentClipId());
    }
}
