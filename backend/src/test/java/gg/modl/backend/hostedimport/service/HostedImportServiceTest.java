package gg.modl.backend.hostedimport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.failure.ConstraintViolations;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.failure.DiskFullNotice;
import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.intake.ArchiveTransport;
import gg.modl.backend.hostedimport.intake.ImportArchiveFiles;
import gg.modl.backend.hostedimport.intake.LinkDownloader;
import gg.modl.backend.hostedimport.intake.LinkPolicy;
import gg.modl.backend.hostedimport.job.ArchiveSession;
import gg.modl.backend.hostedimport.job.HostedImportActivity;
import gg.modl.backend.hostedimport.job.ImportApplier;
import gg.modl.backend.hostedimport.job.ImportCompletion;
import gg.modl.backend.hostedimport.job.ImportEligibility;
import gg.modl.backend.hostedimport.job.ImportNotices;
import gg.modl.backend.hostedimport.job.ImportOutcomes;
import gg.modl.backend.hostedimport.job.ImportPlan;
import gg.modl.backend.hostedimport.job.ImportPlanFactory;
import gg.modl.backend.hostedimport.job.ImportStates;
import gg.modl.backend.hostedimport.job.ImportVerifier;
import gg.modl.backend.hostedimport.job.ImportWorker;
import gg.modl.backend.hostedimport.mapping.ArchiveIndex;
import gg.modl.backend.hostedimport.mapping.ImportContext;
import gg.modl.backend.hostedimport.mapping.ImportedIds;
import gg.modl.backend.hostedimport.mapping.ImportedTypes;
import gg.modl.backend.hostedimport.mapping.RoleMapper;
import gg.modl.backend.hostedimport.mapping.SettingsImport.SettingsImportPlan;
import gg.modl.backend.hostedimport.mapping.StaffPlan;
import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportJob;
import gg.modl.backend.hostedimport.model.ImportPhase;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.model.ImportSource;
import gg.modl.backend.hostedimport.model.ImportStatus;
import gg.modl.backend.hostedimport.model.RetentionChoice;
import gg.modl.backend.hostedimport.repository.SettingsHostedImportStateRepository;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.retry.RetryPause;
import gg.modl.backend.infrastructure.retry.UntilStored;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.player.address.IpHistoryPolicy;
import gg.modl.backend.replay.settings.ReplayRetentionSettingsService;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.storage.ConfirmedStorageTotal;
import gg.modl.backend.storage.service.StorageOwnerMarker;
import gg.modl.backend.storage.service.StorageOwnership;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HostedImportServiceTest {
    private static final String ID = "aaaaaaaa-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final String OTHER_ID = "bbbbbbbb-0a53-4b8e-9d1c-0c8f0f0d2a11";
    private static final String LINK = "https://modl-exports.s3.us-east-005.backblazeb2.com/a.zip?X-Amz-Signature=abc";
    private static final String STAFF = "665f1c2e8b3e4a00123456aa";

    @TempDir
    Path directory;

    private final QueuedWorker worker = new QueuedWorker();
    private final ArchiveSession session = new ArchiveSession();
    private InstanceTestKit kit;
    private byte[] archive;
    private ScriptedFiles files;
    private ScriptedStates repository;
    private ImportStates states;
    private HostedImportService service;

    @BeforeEach
    void setUp() throws IOException {
        kit = InstanceTestKit.startWithInjectedRetries(directory.resolve("database"));
        archive = Files.readAllBytes(new HostedArchiveFixture()
            .line("staffs", "{\"_id\":\"" + STAFF + "\",\"email\":\"mod@example.com\",\"username\":\"Moderator\",\"role\":\"mods\"}")
            .write(directory.resolve("source")));
        files = new ScriptedFiles(directory.resolve("data"));
        repository = new ScriptedStates(kit);
        states = new ImportStates(repository, kit.unitOfWork());
        RetryPause pause = (delay, stop) -> kit.clock().advance(delay);
        ImportNotices notices = mock(ImportNotices.class);
        PanelActionAuditor auditor = mock(PanelActionAuditor.class);
        ImportOutcomes outcomes = new ImportOutcomes(states,
            new ConstraintViolations(DatabaseDialect.SQLITE, new DiskFullNotice(mock(OperatorNotice.class), kit.clock())), files, session,
            notices, pause, new UntilStored(pause), kit.clock());
        service = new HostedImportService(states, repository, mock(ImportEligibility.class), files, new LinkPolicy(),
            new LinkDownloader(this::response, files, pause), worker,
            new ImportVerifier(states, files, session, outcomes, worker, IpHistoryPolicy.ofDays(365), () -> true, DatabaseDialect.SQLITE,
                kit.clock()),
            mock(ImportApplier.class), outcomes,
            new ImportCompletion(auditor, kit.instanceService(), states, session, mock(ConfirmedStorageTotal.class), notices,
                kit.unitOfWork()),
            notices, session, planFactory(), new HostedImportActivity(states), runningMaintenance(), ownedStorage(),
            new DataRetentionSettingsService(kit.documents(), auditor), new ReplayRetentionSettingsService(kit.documents(), auditor), auditor,
            kit.unitOfWork(), kit.clock());
    }

    @AfterEach
    void tearDown() {
        worker.stop();
        kit.close();
    }

    @Test
    void anUploadIsReceivedVerifiedAndStarted() {
        String importId = reviewedUpload();

        ImportJob applying = service.start(kit.server(), start(importId, Set.of(STAFF)));

        assertThat(applying.status()).isEqualTo(ImportStatus.APPLYING);
        assertThat(files.exists(importId)).isTrue();
        assertThat(repository.choices()).isPresent();
    }

    @Test
    void aFileThatCannotBeCreatedFailsTheUploadInsteadOfBlockingTheNextOne() {
        files.failCreate = true;

        assertThatThrownBy(() -> service.beginUpload(kit.server(), new ImportRequests.BeginUpload(archive.length, "export.zip", null)))
            .isInstanceOf(UncheckedIOException.class);
        assertThat(job().status()).isEqualTo(ImportStatus.FAILED);
        assertThat(job().reason()).isEqualTo(ImportReason.UNEXPECTED);

        files.failCreate = false;
        assertThat(service.beginUpload(kit.server(), new ImportRequests.BeginUpload(archive.length, "export.zip", null)).status())
            .isEqualTo(ImportStatus.RECEIVING);
    }

    @Test
    void aDownloadWhoseFileCannotBeCreatedIsRecordedByTheWorker() {
        files.failCreate = true;

        assertThat(service.startDownload(kit.server(), new ImportRequests.StartDownload(LINK, null)).status())
            .isEqualTo(ImportStatus.DOWNLOADING);
        worker.runAll();

        assertThat(job().status()).isEqualTo(ImportStatus.FAILED);
        assertThat(job().reason()).isEqualTo(ImportReason.UNEXPECTED);
    }

    @Test
    void aProgressThatCannotBeStoredDoesNotEndTheDownload() {
        service.startDownload(kit.server(), new ImportRequests.StartDownload(LINK, null));
        repository.refuse(job -> job.status() == ImportStatus.DOWNLOADING, Integer.MAX_VALUE);

        worker.runAll();

        assertThat(job().status()).isEqualTo(ImportStatus.REVIEW);
        assertThat(session.indexFor(job().id())).isPresent();
    }

    @Test
    void aDatabaseThatIsAwayWhenTheDownloadEndsIsWaitedFor() {
        service.startDownload(kit.server(), new ImportRequests.StartDownload(LINK, null));
        repository.refuse(job -> job.status() == ImportStatus.VERIFYING && job.archive() == null, 1);

        worker.runAll();

        assertThat(job().status()).isEqualTo(ImportStatus.REVIEW);
        assertThat(job().reason()).isNull();
    }

    @Test
    void aChunkAtTheWrongPlaceOrOfTheWrongLengthIsRefusedAndTheUploadGoesOn() {
        String importId = begunUpload();

        assertCode(() -> service.receiveChunk(importId, 0, -1, bytes(archive)), "IMPORT_LENGTH_REQUIRED");
        assertCode(() -> service.receiveChunk(importId, 0, HostedImportService.MAX_CHUNK_BYTES + 1L, bytes(archive)), "IMPORT_CHUNK_TOO_LARGE");
        assertCode(() -> service.receiveChunk(importId, 5, 10, bytes(archive)), "IMPORT_UPLOAD_OFFSET");
        assertCode(() -> service.receiveChunk(importId, 0, 0, bytes(archive)), "IMPORT_UPLOAD_OFFSET");
        assertCode(() -> service.receiveChunk(importId, 0, archive.length + 1L, bytes(archive)), "IMPORT_UPLOAD_OFFSET");
        assertCode(() -> service.receiveChunk(importId, 0, 10, bytes(new byte[3])), "IMPORT_UPLOAD_OFFSET");
        assertCode(() -> service.completeUpload(importId), "IMPORT_UPLOAD_INCOMPLETE");

        assertThat(service.receiveChunk(importId, 0, archive.length, bytes(archive)).receivedBytes()).isEqualTo(archive.length);
    }

    @Test
    void aDiskThatFillsUpDuringAChunkKeepsTheUploadOpen() {
        String importId = begunUpload();
        files.failAppend = true;

        assertCode(() -> service.receiveChunk(importId, 0, archive.length, bytes(archive)), "IMPORT_DISK_SPACE");
        assertThat(job().status()).isEqualTo(ImportStatus.RECEIVING);

        files.failAppend = false;
        assertThat(service.receiveChunk(importId, 0, archive.length, bytes(archive)).receivedBytes()).isEqualTo(archive.length);
    }

    @Test
    void anUploadWhoseFileIsGoneFails() {
        String importId = begunUpload();
        files.delete(importId);

        assertCode(() -> service.receiveChunk(importId, 0, archive.length, bytes(archive)), "IMPORT_WRONG_STATE");

        assertThat(job().status()).isEqualTo(ImportStatus.FAILED);
        assertThat(job().reason()).isEqualTo(ImportReason.ARCHIVE_MISSING);
    }

    @Test
    void anUnknownStaffMemberRefusesTheStartAndKeepsTheReview() {
        String importId = reviewedUpload();

        assertCode(() -> service.start(kit.server(), start(importId, Set.of("nobody"))), "IMPORT_STAFF_SELECTION");

        assertThat(job().status()).isEqualTo(ImportStatus.REVIEW);
        assertThat(session.indexFor(importId)).isPresent();
        assertThat(repository.choices()).isEmpty();
    }

    @Test
    void aDiscardAfterTheStartStopsNothing() {
        String importId = reviewedUpload();
        service.start(kit.server(), start(importId, Set.of()));

        assertCode(() -> service.discard(importId), "IMPORT_WRONG_STATE");

        assertThat(worker.stopSignal(importId).getAsBoolean()).isFalse();
        assertThat(files.exists(importId)).isTrue();
        assertThat(session.indexFor(importId)).isPresent();
    }

    @Test
    void aStartAfterTheDiscardFindsNothing() {
        String importId = reviewedUpload();

        service.discard(importId);

        assertCode(() -> service.start(kit.server(), start(importId, Set.of())), "IMPORT_NOT_FOUND");
        assertThat(worker.stopSignal(importId).getAsBoolean()).isTrue();
        assertThat(files.exists(importId)).isFalse();
        assertThat(session.indexFor(importId)).isEmpty();
    }

    @Test
    void aDiscardThatCannotBeStoredCancelsNothing() {
        String importId = reviewedUpload();
        repository.failDelete = true;

        assertThatThrownBy(() -> service.discard(importId)).isInstanceOf(IllegalStateException.class);

        assertThat(worker.stopSignal(importId).getAsBoolean()).isFalse();
        assertThat(files.exists(importId)).isTrue();
        assertThat(session.indexFor(importId)).isPresent();
        assertThat(job().status()).isEqualTo(ImportStatus.REVIEW);
    }

    @Test
    void finishingEarlyRemovesTheArchive() {
        stored(ImportStatus.PAUSED, ImportPhase.ACCESS);
        files.create(ID);

        assertThat(service.finish(kit.server(), ID).status()).isEqualTo(ImportStatus.COMPLETED);

        assertThat(files.exists(ID)).isFalse();
    }

    @Test
    void everyActionIsRefusedInEveryStatusItIsNotMadeFor() {
        Set<ImportStatus> discardable = EnumSet.of(ImportStatus.RECEIVING, ImportStatus.DOWNLOADING, ImportStatus.VERIFYING,
            ImportStatus.REVIEW, ImportStatus.FAILED);
        assertAllowedOnly(Set.of(ImportStatus.RECEIVING), ImportPhase.VERIFY, id -> service.receiveChunk(id, 0, 1, bytes(new byte[1])));
        assertAllowedOnly(Set.of(ImportStatus.RECEIVING), ImportPhase.VERIFY, service::completeUpload);
        assertAllowedOnly(Set.of(ImportStatus.REVIEW), ImportPhase.VERIFY, id -> service.start(kit.server(), start(id, Set.of())));
        assertAllowedOnly(Set.of(ImportStatus.PAUSED), ImportPhase.PLAYERS, service::resume);
        assertAllowedOnly(Set.of(ImportStatus.PAUSED), ImportPhase.PLAYERS, id -> service.abandon(kit.server(), id));
        assertAllowedOnly(Set.of(ImportStatus.PAUSED), ImportPhase.ACCESS, id -> service.finish(kit.server(), id));
        assertAllowedOnly(discardable, ImportPhase.VERIFY, service::discard);
    }

    @Test
    void aPausedImportOffersOnlyTheWayOutOfItsPhase() {
        stored(ImportStatus.PAUSED, ImportPhase.PLAYERS);
        assertCode(() -> service.finish(kit.server(), ID), "IMPORT_WRONG_STATE");

        stored(ImportStatus.PAUSED, ImportPhase.ACCESS);
        assertCode(() -> service.abandon(kit.server(), ID), "IMPORT_WRONG_STATE");

        kit.unitOfWork().write(() -> {
            states.transitionInUnit(ID, ImportStatus.PAUSED, job -> job.withReason(ImportReason.ARCHIVE_MISSING));
        });
        assertCode(() -> service.resume(ID), "IMPORT_WRONG_STATE");
    }

    @Test
    void aPausedImportCanBeResumedOrAbandonedBeforeStaffAccess() {
        stored(ImportStatus.PAUSED, ImportPhase.PLAYERS);
        assertThat(service.resume(ID).status()).isEqualTo(ImportStatus.APPLYING);

        stored(ImportStatus.PAUSED, ImportPhase.PLAYERS);
        files.create(ID);
        assertThat(service.abandon(kit.server(), ID).status()).isEqualTo(ImportStatus.ABANDONED);
        assertThat(files.exists(ID)).isFalse();
    }

    private void assertAllowedOnly(Set<ImportStatus> allowed, ImportPhase phase, Consumer<String> action) {
        for (ImportStatus status : ImportStatus.values()) {
            stored(status, phase);
            assertCode(() -> action.accept(OTHER_ID), "IMPORT_NOT_FOUND");
            if (!allowed.contains(status)) {
                assertCode(() -> action.accept(ID), "IMPORT_WRONG_STATE");
                assertThat(job().status()).isEqualTo(status);
                assertThat(worker.stopSignal(ID).getAsBoolean()).as("%s keeps its worker", status).isFalse();
            }
        }
    }

    private void stored(ImportStatus status, ImportPhase phase) {
        kit.unitOfWork().write(() -> {
            repository.deleteAll();
            repository.insert(ImportJob.started(ID, ImportSource.UPLOAD, "export.zip", 10, null, kit.clock().instant())
                .withStatus(status).withPhase(phase));
        });
    }

    private String begunUpload() {
        return service.beginUpload(kit.server(), new ImportRequests.BeginUpload(archive.length, "export.zip", null)).id();
    }

    private String reviewedUpload() {
        String importId = begunUpload();
        service.receiveChunk(importId, 0, archive.length, bytes(archive));
        service.completeUpload(importId);
        worker.runAll();
        assertThat(job().status()).as("reason %s", job().reason()).isEqualTo(ImportStatus.REVIEW);
        return importId;
    }

    private ImportJob job() {
        return states.current().orElseThrow();
    }

    private ArchiveTransport.Response response(URI link, long fromByte, String etag) {
        return new ArchiveTransport.Response(fromByte == 0 ? 200 : 206, OptionalLong.of(archive.length - fromByte), Optional.empty(),
            new ByteArrayInputStream(Arrays.copyOfRange(archive, (int) fromByte, archive.length)));
    }

    private static ImportRequests.Start start(String importId, Set<String> staff) {
        return new ImportRequests.Start(importId, staff, false, RetentionChoice.KEEP_HISTORY);
    }

    private static InputStream bytes(byte[] content) {
        return new ByteArrayInputStream(content);
    }

    private static void assertCode(ThrowingCallable action, String code) {
        assertThatThrownBy(action).isInstanceOf(HostedImportException.class)
            .extracting(refusal -> ((BaseApplicationException) refusal).getMachineCode()).isEqualTo(code);
    }

    private static ImportPlanFactory planFactory() {
        ImportPlanFactory factory = mock(ImportPlanFactory.class);
        when(factory.plan(any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            ArchiveIndex index = call.getArgument(1);
            RoleMapper roles = mock(RoleMapper.class);
            StaffPlan staff = StaffPlan.of(index, new ImportedIds(index.manifest().exportId()), "owner@example.com", roles);
            SettingsImportPlan settings = new SettingsImportPlan(Optional.empty(), new ImportedTypes(List.of(), List.of(), true), Map.of(),
                null, Set.of(), Set.of());
            return new ImportPlan(mock(ImportContext.class), settings, roles, staff);
        });
        return factory;
    }

    private static MaintenanceOperations runningMaintenance() {
        MaintenanceOperations maintenance = mock(MaintenanceOperations.class);
        when(maintenance.startDurable(any(), any())).thenAnswer(call -> call.<Supplier<?>>getArgument(1).get());
        return maintenance;
    }

    private static StorageOwnership ownedStorage() {
        StorageOwnership ownership = mock(StorageOwnership.class);
        when(ownership.verify()).thenReturn(new StorageOwnerMarker.Verdict(true, false, null));
        return ownership;
    }

    private static final class QueuedWorker extends ImportWorker {
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        @Override
        public void submit(Runnable task) {
            tasks.add(task);
        }

        private void runAll() {
            for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
                task.run();
            }
        }
    }

    private static final class ScriptedFiles extends ImportArchiveFiles {
        private boolean failCreate;
        private boolean failAppend;

        private ScriptedFiles(Path dataDirectory) {
            super(new DataDirectoryProperties(dataDirectory.toString()));
        }

        @Override
        public void create(String importId) {
            if (failCreate) {
                throw new UncheckedIOException(new IOException("read-only file system"));
            }
            super.create(importId);
        }

        @Override
        public long append(String importId, long offset, InputStream body, long length) {
            if (failAppend) {
                throw new ImportFailure(ImportReason.DISK_SPACE);
            }
            return super.append(importId, offset, body, length);
        }

        @Override
        public long shortfall(long incomingBytes) {
            return 0;
        }
    }

    private static final class ScriptedStates extends SettingsHostedImportStateRepository {
        private Predicate<ImportJob> refused = job -> false;
        private int refusals;
        private boolean failDelete;

        private ScriptedStates(InstanceTestKit kit) {
            super(kit.settingsRepository(), kit.database().jsonColumns());
        }

        private void refuse(Predicate<ImportJob> jobs, int times) {
            refused = jobs;
            refusals = times;
        }

        @Override
        public boolean replace(long expectedVersion, ImportJob job) {
            if (refusals > 0 && refused.test(job)) {
                refusals--;
                throw new DatabaseUnavailableException(DatabaseUnavailableException.Reason.LOCK_LOST);
            }
            return super.replace(expectedVersion, job);
        }

        @Override
        public void deleteAll() {
            if (failDelete) {
                throw new IllegalStateException("The settings table is not writable");
            }
            super.deleteAll();
        }
    }
}
