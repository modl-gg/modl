package gg.modl.backend.retention.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.repository.AgeRetainedRecords;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class AgeRetentionTaskTest {
    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final Server server = TestServers.server("server", "admin@example.com");
    private final AgeRetainedRecords records = mock(AgeRetainedRecords.class);

    @Test
    void deletesRecordsOlderThanTheRetentionPeriodUntilABatchComesBackShort() {
        Instant cutoff = NOW.minus(Duration.ofDays(30));
        when(records.deleteOldestBatch(cutoff, 2)).thenReturn(2L, 2L, 1L);

        long removed = task(anyServer -> Duration.ofDays(30), 10).purge(server, NOW);

        assertThat(removed).isEqualTo(5);
        verify(records, times(3)).deleteOldestBatch(cutoff, 2);
    }

    @Test
    void stopsAtTheBatchLimitAndLeavesTheRestForTheNextRun() {
        Instant cutoff = NOW.minus(Duration.ofDays(30));
        when(records.deleteOldestBatch(cutoff, 2)).thenReturn(2L);

        long removed = task(anyServer -> Duration.ofDays(30), 3).purge(server, NOW);

        assertThat(removed).isEqualTo(6);
        verify(records, times(3)).deleteOldestBatch(cutoff, 2);
    }

    @Test
    void anAgeFromTheSettingsIsReadAtEveryPurge() {
        DataRetentionSettingsService settingsService = mock(DataRetentionSettingsService.class);
        when(settingsService.getDataRetentionSettings(server))
            .thenReturn(new DataRetentionSettings(30, 365, 10, 7), new DataRetentionSettings(30, 90, 10, 7));
        AgeRetentionTask task = task(
            current -> Duration.ofDays(settingsService.getDataRetentionSettings(current).getAuditLogDays()), 10);

        task.purge(server, NOW);
        task.purge(server, NOW);

        verify(records).deleteOldestBatch(NOW.minus(Duration.ofDays(365)), 2);
        verify(records).deleteOldestBatch(NOW.minus(Duration.ofDays(90)), 2);
    }

    private AgeRetentionTask task(Function<Server, Duration> age, int maxBatches) {
        return new AgeRetentionTask("records", records, age,
            new TimedDrain(2, maxBatches, Duration.ofMinutes(2), () -> 0L, () -> true));
    }
}
