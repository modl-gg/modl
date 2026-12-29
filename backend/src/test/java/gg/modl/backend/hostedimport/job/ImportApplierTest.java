package gg.modl.backend.hostedimport.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.failure.ConstraintViolations;
import gg.modl.backend.database.failure.DiskFullNotice;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.model.ImportChoices;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.model.RetentionChoice;
import gg.modl.backend.hostedimport.model.RetentionPlan;
import gg.modl.backend.hostedimport.repository.SettingsHostedImportStateRepository;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.retry.RetryPause;
import gg.modl.backend.infrastructure.retry.UntilStored;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.player.address.IpHistoryPolicy;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.service.ImportedStaffAccounts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportApplierTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";

    @TempDir
    Path directory;

    private final ArchiveSession session = new ArchiveSession();
    private final ImportWorker worker = new ImportWorker();
    private final FinishStep finish = phase(mock(FinishStep.class), ImportPhase.FINISH);
    private InstanceTestKit kit;
    private ImportArchiveFiles files;
    private ImportStates states;
    private ImportApplier applier;

    @BeforeEach
    void setUp() throws IOException {
        kit = InstanceTestKit.startWithInjectedRetries(directory.resolve("database"));
        files = new ImportArchiveFiles(new DataDirectoryProperties(directory.resolve("data").toString()));
        SettingsHostedImportStateRepository repository =
            new SettingsHostedImportStateRepository(kit.settingsRepository(), kit.database().jsonColumns());
        states = new ImportStates(repository, kit.unitOfWork());
        applier = applier(repository);
        files.create(ID);
        Files.write(files.pathOf(ID), Files.readAllBytes(new HostedArchiveFixture().write(directory.resolve("source"))));
        kit.unitOfWork().write(() -> {
            repository.insert(applying());
            repository.saveChoices(new ImportChoices(Set.of(), false,
                new RetentionPlan(RetentionChoice.STANDARD, 30, 365, true, 10, false, 0, 0, 0, 0)));
        });
        doAnswer(run -> states.transition(ID, ImportStatus.APPLYING, job -> job.withStatus(ImportStatus.COMPLETED))).when(finish).run(any());
    }

    @AfterEach
    void tearDown() {
        worker.stop();
        kit.close();
    }

    @Test
    void aFinishedImportDeletesItsArchive() {
        applier.apply(ID, false);

        assertThat(job().status()).isEqualTo(ImportStatus.COMPLETED);
        assertThat(files.exists(ID)).isFalse();
    }

    @Test
    void aMissingFilePausesTheImportForGood() {
        files.delete(ID);

        applier.apply(ID, false);

        assertPaused(ImportReason.ARCHIVE_MISSING, false);
        verify(finish, never()).run(any());
    }

    @Test
    void aFileThatIsNoLongerTheVerifiedOnePausesTheImportForGood() throws Exception {
        Files.write(files.pathOf(ID), new byte[] {1}, StandardOpenOption.APPEND);

        applier.apply(ID, false);

        assertPaused(ImportReason.ARCHIVE_MISSING, false);
        verify(finish, never()).run(any());
    }

    @Test
    void aReadErrorKeepsTheImportResumableAndAResumeFinishesIt() {
        doThrow(new ImportFailure(ImportReason.ARCHIVE_DAMAGED, new IOException("Input/output error")))
            .doAnswer(run -> states.transition(ID, ImportStatus.APPLYING, job -> job.withStatus(ImportStatus.COMPLETED)))
            .when(finish).run(any());

        applier.apply(ID, false);
        assertPaused(ImportReason.UNEXPECTED, true);
        assertThat(session.indexFor(ID)).isEmpty();
        assertThat(files.exists(ID)).isTrue();

        states.transition(ID, ImportStatus.PAUSED, job -> job.withStatus(ImportStatus.APPLYING).withReason(null));
        applier.apply(ID, false);

        assertThat(job().status()).isEqualTo(ImportStatus.COMPLETED);
        assertThat(files.exists(ID)).isFalse();
    }

    @Test
    void aStepThatRunsOutOfMemoryPausesTheImport() {
        doThrow(new OutOfMemoryError()).when(finish).run(any());

        applier.apply(ID, false);

        assertPaused(ImportReason.UNEXPECTED, true);
    }

    private void assertPaused(ImportReason reason, boolean resumable) {
        assertThat(job().status()).isEqualTo(ImportStatus.PAUSED);
        assertThat(job().reason()).isEqualTo(reason);
        assertThat(job().canResume()).isEqualTo(resumable);
    }

    private ImportJob job() {
        return states.current().orElseThrow();
    }

    private ImportJob applying() {
        return ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", files.size(ID), null, kit.clock().instant())
            .withArchiveSha256(files.sha256(ID, () -> false))
            .withStatus(ImportStatus.APPLYING)
            .withAcceptedAt(kit.clock().instant())
            .withPhase(ImportPhase.FINISH);
    }

    private ImportApplier applier(SettingsHostedImportStateRepository repository) {
        RetryPause pause = (delay, stop) -> kit.clock().advance(delay);
        ImportNotices notices = mock(ImportNotices.class);
        ImportOutcomes outcomes = new ImportOutcomes(states,
            new ConstraintViolations(DatabaseDialect.SQLITE, new DiskFullNotice(mock(OperatorNotice.class), kit.clock())), files, session,
            notices, pause, new UntilStored(pause), kit.clock());
        ImportedStaffAccounts accounts = mock(ImportedStaffAccounts.class);
        when(accounts.ownerRecord(any())).thenReturn(Optional.empty());
        InstanceContext instance = mock(InstanceContext.class);
        Server server = mock(Server.class);
        when(server.getAdminEmail()).thenReturn("owner@example.com");
        when(instance.instance()).thenReturn(server);
        RecordSteps records = mock(RecordSteps.class);
        List<PhaseStep> recordSteps = steps(EnumSet.range(ImportPhase.TICKETS, ImportPhase.AUDIT_LOGS));
        when(records.steps()).thenReturn(recordSteps);
        AccessSteps access = mock(AccessSteps.class);
        List<PhaseStep> accessSteps = steps(EnumSet.of(ImportPhase.ACCESS, ImportPhase.SUBSCRIPTIONS));
        when(access.steps()).thenReturn(accessSteps);
        return new ImportApplier(states, repository, files, session, outcomes, worker, notices, mock(ImportPlanFactory.class),
            mock(RecordUnits.class), accounts, instance, IpHistoryPolicy.ofDays(365), kit.clock(),
            phase(mock(BeginStep.class), ImportPhase.BEGIN), phase(mock(ConfigurationStep.class), ImportPhase.CONFIGURATION),
            phase(mock(FilesStep.class), ImportPhase.FILES), records, access, finish);
    }

    private static List<PhaseStep> steps(Set<ImportPhase> phases) {
        return phases.stream().map(phase -> phase(mock(PhaseStep.class), phase)).toList();
    }

    private static <T extends PhaseStep> T phase(T step, ImportPhase phase) {
        when(step.phase()).thenReturn(phase);
        return step;
    }
}
