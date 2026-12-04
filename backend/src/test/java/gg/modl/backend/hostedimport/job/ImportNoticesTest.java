package gg.modl.backend.hostedimport.job;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportSubject;
import gg.modl.backend.hostedimport.model.ImportTally;
import gg.modl.backend.hostedimport.model.SubjectCount;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.instance.PublicUrls;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ImportNoticesTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final Instant NOW = Instant.parse("2026-11-23T00:00:00Z");
    private static final String PAUSED_LINE = "The import from modl.gg paused: {}. Open {} to {}.";
    private static final String FINISHED_LINE = "The import from modl.gg finished: {}, {}, {}, and {}. See the report at {}.";
    private static final String SETUP_PAGE ="http://203.0.113.5:8080/setup";
    private static final String IMPORT_PAGE = SETUP_PAGE + "/import";

    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final PublicUrls publicUrls = mock(PublicUrls.class);
    private final ImportNotices notices = new ImportNotices(notice, publicUrls);

    @BeforeEach
    void hostNeutralSetupPage() {
        when(publicUrls.knownOrigin()).thenReturn(Optional.empty());
        when(publicUrls.hostNeutralSetupPage()).thenReturn(SETUP_PAGE);
    }

    @Test
    void aResumablePauseNamesResume() {
        notices.paused(paused(ImportPhase.PLAYERS, ImportReason.DISK_SPACE));

        verify(notice).publish(PAUSED_LINE, "not enough free disk space", IMPORT_PAGE, "resume it");
    }

    @Test
    void aMissingArchiveBeforeStaffAccessNamesAbandon() {
        notices.paused(paused(ImportPhase.PLAYERS, ImportReason.ARCHIVE_MISSING));

        verify(notice).publish(PAUSED_LINE, "the archive file is missing or changed", IMPORT_PAGE, "abandon it");
    }

    @Test
    void aMissingArchiveFromStaffAccessOnNamesFinish() {
        notices.paused(paused(ImportPhase.ACCESS, ImportReason.ARCHIVE_MISSING));

        verify(notice).publish(PAUSED_LINE, "the archive file is missing or changed", IMPORT_PAGE,
            "finish it with the imported data");
    }

    @Test
    void theFinishedLineCountsOneInTheSingular() {
        notices.finished(tally(1, 1, 1, 1));

        verify(notice).publish(FINISHED_LINE, "1 player", "1 punishment", "1 ticket", "1 file", IMPORT_PAGE);
    }

    @Test
    void theFinishedLineCountsOtherAmountsInThePlural() {
        notices.finished(tally(120004, 6, 0, 4));

        verify(notice).publish(FINISHED_LINE, "120004 players", "6 punishments", "0 tickets", "4 files", IMPORT_PAGE);
    }

    @Test
    void theWaitingLineNamesItsLimitWithItsUnit() {
        notices.waiting(ImportReason.DISK_SPACE, Duration.ofHours(1));

        verify(notice).publish("The import from modl.gg is waiting: {}. modl keeps trying for up to {}.",
            "not enough free disk space", "60 minutes");
    }

    private static ImportTally tally(long players, long punishments, long tickets, long files) {
        return new ImportTally(Map.of(
            ImportSubject.PLAYERS, imported(players),
            ImportSubject.PUNISHMENTS, imported(punishments),
            ImportSubject.TICKETS, imported(tickets),
            ImportSubject.FILES, imported(files)), Map.of());
    }

    private static SubjectCount imported(long count) {
        return new SubjectCount(count, count, 0, 0);
    }

    private static ImportJob paused(ImportPhase phase, ImportReason reason) {
        return ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, NOW).withPhase(phase).paused(reason, NOW);
    }
}
