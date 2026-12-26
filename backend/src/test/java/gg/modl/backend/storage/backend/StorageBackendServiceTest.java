package gg.modl.backend.storage.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.sql.DatabaseWorkExecutor;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.instance.PanelLocations;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.maintenance.MaintenanceConflicts;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceLease;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.repository.StorageReservationRepository;
import gg.modl.backend.storage.s3.S3ConnectionResult;
import gg.modl.backend.storage.s3.S3ConnectionTester;
import gg.modl.backend.storage.s3.S3ObjectStorage;
import gg.modl.backend.storage.s3.S3StorageFactory;
import gg.modl.backend.storage.service.StorageOwnerMarker;
import gg.modl.backend.support.MutableClock;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageBackendServiceTest {
    private static final String OWNER = "owner@example.com";
    private static final StorageProperties.S3 BUCKET = new StorageProperties.S3("https://s3.invalid", "eu-1", "modl", "AKID",
        "secret", null);
    private static final String FORMER_BASE = "https://cdn.example.com/media";
    private static final Duration AWAIT = Duration.ofSeconds(10);
    private static final Duration POLL = Duration.ofMillis(20);

    @TempDir
    Path dataDirectory;
    @TempDir
    Path storageRoot;

    private InstanceTestKit kit;
    private StorageBackends backends;
    private StorageBackendSettingsStore settings;
    private InMemoryStorageTransfers transfers;
    private StorageOwnerMarker ownerMarker;
    private final AtomicBoolean importRunning = new AtomicBoolean();
    private final AtomicBoolean databaseMoving = new AtomicBoolean();
    private final AtomicBoolean failNextSettingsUpdate = new AtomicBoolean();
    private final MutableClock backendsClock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final List<S3ObjectStorage> s3Clients = new CopyOnWriteArrayList<>();
    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final StorageReservationRepository reservations = mock(StorageReservationRepository.class);
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final DatabaseWorkExecutor databaseWork = new DatabaseWorkExecutor(1, 1);
    private OldCopyRemoval oldCopyRemoval;
    private SwitchableObjectStorage storage;
    private MaintenanceOperations maintenance;
    private StorageBackendService service;

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        backends = new StorageBackends(StorageTestBackends.local(storageRoot), backendsClock, connection -> {
            S3ObjectStorage client = spy(S3StorageFactory.create(connection, backendsClock));
            s3Clients.add(client);
            return client;
        });
        settings = new StorageBackendSettingsStore(kit.documents(), kit.unitOfWork()) {
            @Override
            StorageBackendSettings update(UnaryOperator<StorageBackendSettings> change) {
                if (failNextSettingsUpdate.getAndSet(false)) {
                    throw new IllegalStateException("database busy");
                }
                return super.update(change);
            }
        };
        transfers = new InMemoryStorageTransfers();
        ownerMarker = mock(StorageOwnerMarker.class);
        when(ownerMarker.claim(any())).thenReturn(new StorageOwnerMarker.Verdict(true, false, null));
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (service != null) {
            service.stop();
        }
        databaseWork.close();
        backends.close();
        kit.close();
    }

    @Test
    void aMoveIsRefusedWhileAnImportWritesFiles() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null));
        service = service();
        importRunning.set(true);

        assertThatThrownBy(() -> service.switchTo(kit.server(), OWNER, StorageType.S3))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMessage()).contains("import"));
        assertThat(settings.current().migrationTarget()).isEmpty();
        assertThat(transfers.latest()).isEmpty();
    }

    @Test
    void aRefusedMoveNeitherReachesNorClaimsTheTarget() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null));
        S3ConnectionTester tester = mock(S3ConnectionTester.class);
        service = service(tester);
        importRunning.set(true);

        assertThatThrownBy(() -> service.switchTo(kit.server(), OWNER, StorageType.S3))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(StorageBackendService.IMPORT_RUNNING_CODE));
        verifyNoInteractions(tester);
        verify(ownerMarker, never()).claim(any());
    }

    @Test
    void savingNewS3SettingsWhileLocalIsActiveClosesTheClientOfThePreviousSettings() {
        settings.update(stored -> stored.withS3(BUCKET));
        when(ownerMarker.claim(any())).thenReturn(new StorageOwnerMarker.Verdict(false, false, "another installation"));
        service = service();
        assertThatThrownBy(() -> service.switchTo(kit.server(), OWNER, StorageType.S3))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(StorageBackendService.NOT_OWNED_CODE));
        S3ObjectStorage refusedTarget = s3Clients.getFirst();

        service.saveS3(kit.server(), OWNER, BUCKET.withSecretKey("rotated"));
        backendsClock.advance(StorageBackends.RETIRED_CLIENT_GRACE);
        backends.closeExpiredRetirements();

        verify(refusedTarget).close();
    }

    @Test
    void savingTheS3ConnectionKeepsThePreviousClientOpenForReadsInFlight() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.LOCAL, StorageType.S3).migrated(null));
        service = service();
        S3ObjectStorage previous = s3Clients.getFirst();

        service.saveS3(kit.server(), OWNER, BUCKET.withSecretKey("rotated"));
        backends.closeExpiredRetirements();

        assertThat(s3Clients).hasSize(2);
        assertThat(storage.route().inUse()).doesNotContain(previous);
        verify(previous, never()).close();

        backendsClock.advance(StorageBackends.RETIRED_CLIENT_GRACE);
        backends.closeExpiredRetirements();

        verify(previous).close();
    }

    @Test
    void aFailureWhileSettlingAFinishedMoveIsRecordedAndCanBeRetried() throws InterruptedException {
        settings.update(stored -> stored.migrating(StorageType.LOCAL, StorageType.LOCAL));
        transfers.insert(StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, Instant.EPOCH));
        service = service();
        failNextSettingsUpdate.set(true);

        service.retry(kit.server(), OWNER);
        awaitTrue(() -> transfers.latest().filter(transfer -> transfer.state() == StorageTransferState.FAILED).isPresent());

        verify(notice, timeout(AWAIT.toMillis())).publish("Moving the uploaded files to {} storage stopped. Open {} to retry.",
            "local", PanelLocations.STORAGE);
        assertThat(transfers.latest()).hasValueSatisfying(transfer ->
            assertThat(transfer.lastError()).contains("database busy"));
        assertThat(settings.current().migrationTarget()).isPresent();

        retryOnceTheJobHasEnded();
        awaitTrue(() -> storage.route() instanceof StorageRoute.Stable);

        assertThat(settings.current().migrationTarget()).isEmpty();
    }

    @Test
    void aFinishedCopyWhoseMoveDidNotSettleCanBeRetried() {
        settings.update(stored -> stored.migrating(StorageType.LOCAL, StorageType.LOCAL));
        StorageTransfer finished = StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, Instant.EPOCH);
        transfers.insert(finished);
        transfers.save(finished.finished(StorageTransferState.DONE, Instant.EPOCH));
        service = service();

        StorageBackendView view = service.retry(kit.server(), OWNER);

        assertThat(view.latestTransfer()).hasValueSatisfying(transfer -> assertThat(transfer.id()).isEqualTo("t-1"));
    }

    @Test
    void storageChangesAreRefusedWhileTheDatabaseMoves() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null));
        service = service();
        databaseMoving.set(true);

        assertThatThrownBy(() -> service.switchTo(kit.server(), OWNER, StorageType.S3))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(StorageBackendService.DATABASE_MOVING_CODE));
        assertThatThrownBy(() -> service.retry(kit.server(), OWNER))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(StorageBackendService.DATABASE_MOVING_CODE));
        assertThat(settings.current().migrationTarget()).isEmpty();
        assertThat(transfers.latest()).isEmpty();
    }

    @Test
    void aCopyLeftRunningWithoutAJobCanBeRetried() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.LOCAL, StorageType.S3));
        transfers.insert(StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.S3, Instant.EPOCH));
        service = service();

        StorageBackendView view = service.retry(kit.server(), OWNER);

        assertThat(view.latestTransfer()).hasValueSatisfying(transfer -> assertThat(transfer.id()).isEqualTo("t-1"));
    }

    @Test
    void aCopyWithoutAJobIsShownAsFailedUntilItIsRetried() {
        settings.update(stored -> stored.migrating(StorageType.LOCAL, StorageType.LOCAL));
        transfers.insert(StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, Instant.EPOCH));
        when(reservations.anyCreatedBefore(any())).thenReturn(true);
        service = service();

        assertThat(service.view().latestTransfer()).hasValueSatisfying(transfer -> {
            assertThat(transfer.state()).isEqualTo(StorageTransferState.FAILED);
            assertThat(transfer.lastError()).isEqualTo(StorageBackendService.INTERRUPTED_TRANSFER);
        });

        assertThat(service.retry(kit.server(), OWNER).latestTransfer()).hasValueSatisfying(transfer ->
            assertThat(transfer.state()).isEqualTo(StorageTransferState.RUNNING));
    }

    @Test
    void aStartGoesOnWhenTheInterruptedMoveCannotBeRead() {
        settings.update(stored -> stored.migrating(StorageType.LOCAL, StorageType.LOCAL));
        transfers.insert(StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.LOCAL, Instant.EPOCH));
        service = service();
        transfers.failOnce();

        assertThatCode(service::resumeAfterStart).doesNotThrowAnyException();

        assertThat(service.view().latestTransfer()).hasValueSatisfying(transfer ->
            assertThat(transfer.state()).isEqualTo(StorageTransferState.FAILED));
    }

    @Test
    void aMoveLeftOpenInThePanelBlocksNothingWhileTheEnvironmentDecides() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.LOCAL, StorageType.S3));
        transfers.insert(StorageTransfer.started("t-1", StorageType.LOCAL, StorageType.S3, Instant.EPOCH));
        service = service(mock(S3ConnectionTester.class), new StorageProperties(StorageType.LOCAL, null));

        try (MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThat(update.kind()).isEqualTo(MaintenanceKind.UPDATE);
        }
        assertThat(service.view().latestTransfer()).isEmpty();
        assertThat(settings.current().migrationTarget()).contains(StorageType.S3);
    }

    @Test
    void rotatedKeysReachTheOldCopyWhileLocalStorageIsInUse() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null));
        service = service();
        S3ObjectStorage revoked = s3Clients.getFirst();

        service.saveS3(kit.server(), OWNER, BUCKET.withSecretKey("rotated"));

        assertThat(s3Clients).hasSize(2);
        assertThat(storage.route().retiredCopies()).containsExactly(s3Clients.getLast()).doesNotContain(revoked);
        assertThat(settings.current().oldCopies()).extracting(copy -> copy.connection().secretKey()).containsExactly("rotated");
    }

    @Test
    void theConnectionCannotChangeWhileOldCopiesAreRemoved() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null));
        service = service();
        oldCopyRemoval.start();

        assertThatThrownBy(() -> service.saveS3(kit.server(), OWNER, BUCKET.withSecretKey("rotated")))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(StorageBackendService.REMOVING_OLD_COPIES_CODE));
    }

    @Test
    void oldCopiesAreRemovedOnlyOnceTheAuditEntryIsWritten() throws InterruptedException {
        String key = StorageNamespace.KEY_PREFIX + "tickets/T-1/a.txt";
        LocalObjectStorage local = StorageTestBackends.local(storageRoot);
        StorageTestBackends.put(local, key, "evidence");
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.LOCAL, StorageType.S3).migrated(null));
        when(ownerMarker.inspect(any())).thenReturn(new StorageOwnerMarker.Verdict(true, false, null));
        service = service();
        doThrow(new IllegalStateException("database busy")).when(auditor).recordStaffAction(any(), any(), any());

        assertThatThrownBy(() -> service.removeOldCopies(kit.server(), OWNER)).hasMessageContaining("database busy");

        assertThat(service.view().removingOldCopies()).isFalse();
        assertThat(service.view().oldCopies()).containsExactly(StorageType.LOCAL);
        assertThat(local.exists(key)).isTrue();

        doNothing().when(auditor).recordStaffAction(any(), any(), any());
        service.removeOldCopies(kit.server(), OWNER);
        awaitTrue(() -> settings.current().oldCopies().isEmpty());

        assertThat(local.exists(key)).isFalse();
    }

    @Test
    void duringAMoveThePageShowsWhereNewFilesGo() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.LOCAL, StorageType.S3));
        service = service();

        assertThat(service.view().active()).isEqualTo(StorageType.S3);
    }

    @Test
    void oldCopiesCannotBeRemovedWhileFilesAreMoving() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null)
            .migrating(StorageType.LOCAL, StorageType.S3));
        service = service();

        assertThatThrownBy(() -> service.removeOldCopies(kit.server(), OWNER)).isInstanceOf(ConflictException.class);
    }

    @Test
    void aNewPublicUrlForTheBucketInUseKeepsTheOldLinksWorking() {
        StorageProperties.S3 oldCdn = new StorageProperties.S3("https://s3.invalid", "eu-1", "modl", "AKID", "secret",
            "https://old-cdn.example.com/files");
        StorageProperties.S3 newCdn = new StorageProperties.S3("https://s3.invalid", "eu-1", "modl", "AKID", null,
            "https://new-cdn.example.com/files");
        settings.update(stored -> stored.withS3(oldCdn).migrating(StorageType.LOCAL, StorageType.S3).migrated(null));
        service = service();

        service.saveS3(kit.server(), OWNER, newCdn);

        assertThat(service.origins()).contains("https://old-cdn.example.com", "https://new-cdn.example.com");
        assertThat(storage.keyFromPublicUrl("https://old-cdn.example.com/files/modl_instance/tickets/a.png"))
            .contains("modl_instance/tickets/a.png");
    }

    @Test
    void aStoredSecretIsNotSentToAnotherEndpoint() {
        settings.update(stored -> stored.withS3(BUCKET));
        S3ConnectionTester tester = mock(S3ConnectionTester.class);
        service = service(tester);
        StorageProperties.S3 elsewhere = new StorageProperties.S3("https://attacker.invalid", "eu-1", "modl", "AKID", null, null);

        service.test(elsewhere);

        verify(tester).test(elsewhere);
    }

    @Test
    void managedStorageKeepsServingThePanelChosenBucketAndFormerBases() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(FORMER_BASE)
            .migrating(StorageType.LOCAL, StorageType.S3).migrated(null));
        service = service(mock(S3ConnectionTester.class), new StorageProperties(StorageType.LOCAL, null));

        assertThat(service.origins()).contains("https://s3.invalid", "https://cdn.example.com");
    }

    @Test
    void managedS3AddsItsOwnOriginsToTheStoredOnes() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(FORMER_BASE));
        StorageProperties.S3 managedBucket = new StorageProperties.S3("https://managed.invalid", "eu-1", "files", "AKID", "secret",
            null);
        service = service(mock(S3ConnectionTester.class), new StorageProperties(StorageType.S3, managedBucket));

        assertThat(service.origins()).contains("https://managed.invalid", "https://cdn.example.com")
            .doesNotContain("https://s3.invalid");
    }

    @Test
    void unmanagedStorageServesTheStoredBucketAndFormerBases() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(FORMER_BASE)
            .migrating(StorageType.LOCAL, StorageType.S3).migrated(null));
        service = service();

        assertThat(service.origins()).containsExactly("https://s3.invalid", "https://cdn.example.com");
    }

    @Test
    void storageChangesAreRefusedWhileAnUpdateIsInstalled() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.S3, StorageType.LOCAL).migrated(null));
        service = service();

        try (MaintenanceLease update = maintenance.acquire(MaintenanceKind.UPDATE)) {
            assertThatThrownBy(() -> service.switchTo(kit.server(), OWNER, StorageType.S3))
                .isInstanceOfSatisfying(ConflictException.class, refused ->
                    assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.STORAGE_UPDATE_INSTALLING));
            assertThatThrownBy(() -> service.retry(kit.server(), OWNER))
                .isInstanceOfSatisfying(ConflictException.class, refused ->
                    assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.STORAGE_UPDATE_INSTALLING));
            assertThatThrownBy(() -> service.removeOldCopies(kit.server(), OWNER))
                .isInstanceOfSatisfying(ConflictException.class, refused ->
                    assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.STORAGE_UPDATE_INSTALLING));
        }
        assertThat(settings.current().migrationTarget()).isEmpty();
        assertThat(transfers.latest()).isEmpty();
    }

    @Test
    void anUpdateIsRefusedWhileUploadedFilesMoveAndMovingBackStaysPossible() {
        settings.update(stored -> stored.withS3(BUCKET).migrating(StorageType.LOCAL, StorageType.S3));
        service = service();

        assertThatThrownBy(() -> maintenance.acquire(MaintenanceKind.UPDATE))
            .isInstanceOfSatisfying(ConflictException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(MaintenanceConflicts.UPDATE_STORAGE_MOVING));

        service.switchTo(kit.server(), OWNER, StorageType.LOCAL);

        assertThat(transfers.latest()).hasValueSatisfying(transfer -> assertThat(transfer.target()).isEqualTo(StorageType.LOCAL));
    }

    private StorageBackendService service() {
        S3ConnectionTester tester = mock(S3ConnectionTester.class);
        when(tester.test(any())).thenReturn(new S3ConnectionResult(true, S3ConnectionResult.OK, ""));
        return service(tester);
    }

    private StorageBackendService service(S3ConnectionTester tester) {
        return service(tester, new StorageProperties(null, null));
    }

    private StorageBackendService service(S3ConnectionTester tester, StorageProperties environment) {
        storage = new SwitchableObjectStorage(StorageRoutes.initial(environment, settings.current(), backends));
        oldCopyRemoval = new OldCopyRemoval(ownerMarker, new IdGenerator());
        maintenance = TestMaintenance.with(new StorageMoveActivity(storage, oldCopyRemoval),
            TestMaintenance.activity(MaintenanceKind.HOSTED_IMPORT, importRunning::get),
            TestMaintenance.activity(MaintenanceKind.DATABASE_MOVE, databaseMoving::get));
        return new StorageBackendService(environment, settings, backends, storage, transfers, reservations, tester,
            ownerMarker, oldCopyRemoval, maintenance, kit.unitOfWork(), auditor, notice,
            new ScheduledDatabaseJobs(databaseWork, () -> true, BulkWorkPause.NEVER), Clock.systemUTC());
    }

    private StorageBackendView retryOnceTheJobHasEnded() throws InterruptedException {
        Instant deadline = Instant.now().plus(AWAIT);
        while (true) {
            try {
                return service.retry(kit.server(), OWNER);
            } catch (ConflictException refused) {
                if (!StorageBackendService.NO_FAILED_TRANSFER_CODE.equals(refused.getMachineCode()) || Instant.now().isAfter(deadline)) {
                    throw refused;
                }
                Thread.sleep(POLL.toMillis());
            }
        }
    }

    private static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plus(AWAIT);
        while (!condition.getAsBoolean()) {
            assertThat(Instant.now()).as("waited for the file move").isBefore(deadline);
            Thread.sleep(POLL.toMillis());
        }
    }
}
