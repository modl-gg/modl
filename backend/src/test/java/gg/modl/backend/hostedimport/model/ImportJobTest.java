package gg.modl.backend.hostedimport.model;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.JsonColumns;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ImportJobTest {
    private static final Instant NOW = Instant.parse("2026-11-23T00:00:00Z");

    private final JsonColumns json = new JsonColumns();

    @Test
    void aJobStoredWithTheFormerSizeEstimateIsStillRead() {
        ImportJob job = ImportJob.started("job-1", ImportSource.UPLOAD, "export.zip", 100, null, NOW);
        Map<String, Object> stored = json.readMap(json.write(job));
        stored.put("requiredBytes", 5_000);

        assertThat(json.read(json.write(stored), ImportJob.class)).isEqualTo(job);
    }
}
