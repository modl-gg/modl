package gg.modl.backend.hostedimport.model;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.JsonColumns;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PhaseOrderTest {
    private final JsonColumns json = new JsonColumns();

    @Test
    void aNewImportRunsTicketsBeforePlayersAndLinks() {
        ImportJob job = applying(ImportPhase.FILES);

        assertThat(job.nextPhase()).contains(ImportPhase.TICKETS);
        assertThat(job.withPhase(ImportPhase.TICKETS).nextPhase()).contains(ImportPhase.PLAYERS);
        assertThat(job.withPhase(ImportPhase.LINKS).nextPhase()).contains(ImportPhase.REPLAYS);
    }

    @Test
    void anImportStoredByAnEarlierVersionInPlayersStillImportsItsTickets() {
        ImportJob stored = storedByEarlierVersion(applying(ImportPhase.PLAYERS));

        assertThat(stored.nextPhase()).contains(ImportPhase.LINKS);
        assertThat(stored.enteringPhase(ImportPhase.LINKS, Instant.EPOCH).nextPhase()).contains(ImportPhase.TICKETS);
    }

    @Test
    void anImportStoredByAnEarlierVersionInTicketsDoesNotImportPlayersTwice() {
        ImportJob stored = storedByEarlierVersion(applying(ImportPhase.TICKETS));

        assertThat(stored.nextPhase()).contains(ImportPhase.REPLAYS);
    }

    @Test
    void anImportStoredByAnEarlierVersionBeforeItsRecordsAdoptsTheCurrentOrder() {
        ImportJob stored = storedByEarlierVersion(applying(ImportPhase.FILES));
        ImportJob entered = stored.enteringPhase(ImportPhase.TICKETS, Instant.EPOCH);

        assertThat(stored.nextPhase()).contains(ImportPhase.TICKETS);
        assertThat(entered.phaseOrder()).isEqualTo(PhaseOrder.TICKETS_FIRST);
        assertThat(entered.nextPhase()).contains(ImportPhase.PLAYERS);
    }

    private static ImportJob applying(ImportPhase phase) {
        return ImportJob.started("job", ImportSource.UPLOAD, null, 1, null, Instant.EPOCH)
            .withStatus(ImportStatus.APPLYING).withPhase(phase);
    }

    private ImportJob storedByEarlierVersion(ImportJob job) {
        Map<String, Object> stored = json.readMap(json.write(job));
        stored.remove("phaseOrder");
        ImportJob read = json.read(json.write(stored), ImportJob.class);
        assertThat(read.phaseOrder()).isNull();
        return read;
    }
}
