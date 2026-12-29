package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.LIVE_OUTCOMES;

import gg.modl.backend.database.jooq.tables.records.LiveOutcomesRecord;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitFrame;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.retention.repository.SequencerIdRetention;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
public class JooqLiveOutcomeRepository implements LiveOutcomeRepository {
    private final DSLContext dsl;
    private final SequencerIdRetention<LiveOutcomesRecord> retention;

    public JooqLiveOutcomeRepository(DSLContext dsl, UnitOfWork unitOfWork) {
        this.dsl = dsl;
        this.retention = new SequencerIdRetention<>(dsl, unitOfWork, LIVE_OUTCOMES.ID);
    }

    @Override
    public void insert(LiveOutcomeRow outcome) {
        UnitFrame.requireWrite();
        LiveOutcomesRecord row = new LiveOutcomesRecord();
        row.setId(outcome.id());
        row.setOutcomeTarget(TextLimits.require(LIVE_OUTCOMES.OUTCOME_TARGET, outcome.outcomeTarget()));
        row.setEpisodeId(TextLimits.requireIfPresent(LIVE_OUTCOMES.EPISODE_ID, outcome.episodeId()));
        row.setAgreed(outcome.agreed());
        row.setFingerprint(TextLimits.require(LIVE_OUTCOMES.FINGERPRINT, outcome.fingerprint()));
        row.setDecidedAt(outcome.decidedAt());
        dsl.insertInto(LIVE_OUTCOMES).set(row).execute();
    }

    @Override
    public Map<String, OutcomeCounts> countsByTarget(String fingerprint, Instant since) {
        if (!TextLimits.canMatch(LIVE_OUTCOMES.FINGERPRINT, fingerprint)) {
            return Map.of();
        }
        Map<String, OutcomeCounts> counts = new LinkedHashMap<>();
        dsl.select(LIVE_OUTCOMES.OUTCOME_TARGET, DSL.count(),
                DSL.count().filterWhere(LIVE_OUTCOMES.AGREED.isTrue()))
            .from(LIVE_OUTCOMES)
            .where(ColumnLookups.matches(LIVE_OUTCOMES.FINGERPRINT, fingerprint))
            .and(LIVE_OUTCOMES.DECIDED_AT.ge(since))
            .groupBy(LIVE_OUTCOMES.OUTCOME_TARGET)
            .orderBy(LIVE_OUTCOMES.OUTCOME_TARGET)
            .forEach(row -> counts.put(row.value1(), new OutcomeCounts(row.value2(), row.value3())));
        return counts;
    }

    @Override
    public long deleteOldestBatch(Instant createdBefore, int batchSize) {
        return retention.deleteOldestBatch(createdBefore, batchSize);
    }
}
