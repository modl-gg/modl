package gg.modl.backend.log.repository;

import static gg.modl.backend.database.jooq.Tables.AUDIT_LOGS;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.audit.data.AuditLog;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.io.TempDir;

class AuditLogRepositoryContractTest {
    private static final Instant START = SqlTestDatabase.START;

    @TempDir
    Path directory;

    @SqlContractTest
    void anEntryRoundTripsWithNestedMetadataAndADecimalId(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            AuditLogRepository logs = repository(database);
            Map<String, Object> metadata = Map.of(
                "playerId", "11111111-2222-3333-4444-555555555555",
                "nested", Map.of("dotted.key", List.of("a", "漢"), "$dollar", 7),
                "rollbackDate", START);

            logs.insert(entry("moderation", "Moderator", "Rolled back a ban 😀", START, metadata));

            AuditLog stored = logs.findNewest(null, 1).getFirst();
            long id = database.dsl().select(AUDIT_LOGS.ID).from(AUDIT_LOGS).fetchSingle(AUDIT_LOGS.ID);
            assertThat(stored.getId()).isEqualTo(Long.toString(id));
            assertThat(stored.getCreated()).isEqualTo(START);
            assertThat(stored.getLevel()).isEqualTo("moderation");
            assertThat(stored.getSource()).isEqualTo("Moderator");
            assertThat(stored.getDescription()).isEqualTo("Rolled back a ban 😀");
            assertThat(stored.getMetadata()).isEqualTo(Map.of(
                "playerId", "11111111-2222-3333-4444-555555555555",
                "nested", Map.of("dotted.key", List.of("a", "漢"), "$dollar", 7),
                "rollbackDate", "2026-01-01T00:00:00.000Z"));
        }
    }

    @SqlContractTest
    void anEntryWithoutMetadataReadsBackAsAMutableEmptyMap(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            AuditLogRepository logs = repository(database);
            logs.insert(entry("info", "system", "started", START, null));

            Map<String, Object> metadata = logs.findNewest(null, 1).getFirst().getMetadata();
            metadata.put("seen", true);

            assertThat(metadata).containsOnlyKeys("seen");
            assertThat(database.dsl().fetchCount(AUDIT_LOGS, AUDIT_LOGS.METADATA_JSON.isNull())).isEqualTo(1);
        }
    }

    @SqlContractTest
    void recencyFollowsInsertionEvenWithEqualCreationTimes(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            AuditLogRepository logs = repository(database);
            List.of("first", "second", "third").forEach(text -> logs.insert(entry("info", "system", text, START, null)));

            assertThat(logs.findNewest(null, 10)).extracting(AuditLog::getDescription).containsExactly("third", "second", "first");
            assertThat(logs.findNewest(null, 2)).extracting(AuditLog::getDescription).containsExactly("third", "second");
        }
    }

    @SqlContractTest
    void pagesBeforeAnEntryHaveNoGapAndNoRepeatWhileEntriesArrive(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            AuditLogRepository logs = repository(database);
            List.of("1", "2", "3", "4", "5").forEach(text -> logs.insert(entry("info", "system", text, START, null)));

            List<AuditLog> first = logs.findNewest(null, 2);
            logs.insert(entry("info", "system", "6", START, null));
            List<AuditLog> second = logs.findNewest(idOfLast(first), 2);
            logs.insert(entry("info", "system", "7", START, null));
            List<AuditLog> third = logs.findNewest(idOfLast(second), 2);

            assertThat(first).extracting(AuditLog::getDescription).containsExactly("5", "4");
            assertThat(second).extracting(AuditLog::getDescription).containsExactly("3", "2");
            assertThat(third).extracting(AuditLog::getDescription).containsExactly("1");
            assertThat(logs.findNewest(idOfLast(third), 2)).isEmpty();
        }
    }

    private static long idOfLast(List<AuditLog> page) {
        return Long.parseLong(page.getLast().getId());
    }

    @SqlContractTest
    void aSourceAtTheColumnLimitRoundTrips(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            AuditLogRepository logs = repository(database);
            String widest = "\ud83d\ude00".repeat(TextLimits.limit(AUDIT_LOGS.SOURCE));
            logs.insert(entry("info", widest, "uploaded evidence", START, null));

            assertThat(logs.findNewest(null, 1).getFirst().getSource()).isEqualTo(widest);
        }
    }

    private static AuditLogRepository repository(SqlTestDatabase database) {
        return new JooqAuditLogRepository(database.dsl(), database.unitOfWork(), database.sequencer(), database.jsonColumns());
    }

    private static AuditLog entry(String level, String source, String description, Instant created, Map<String, Object> metadata) {
        return AuditLog.builder()
            .level(level)
            .source(source)
            .description(description)
            .created(created)
            .metadata(metadata)
            .build();
    }
}
