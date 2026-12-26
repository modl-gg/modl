package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.storage.StorageContractFixture;
import gg.modl.backend.storage.UploadOrigin;
import gg.modl.backend.storage.repository.StorageReservation;
import gg.modl.backend.storage.service.StorageDeletionService.SettleOutcome;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.io.TempDir;

class StorageDeletionServiceTest {
    private static final String KEY = "modl_instance/evidence/PUN-1/clip.mp4";
    private static final String OTHER_KEY = "modl_instance/evidence/PUN-1/shot.png";

    @TempDir
    Path directory;

    @SqlContractTest
    void theRecordsAreCommittedGoneBeforeTheObjectsAreTouched(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory, new RetryInjection())) {
            storage.file(KEY, 40);
            storage.reservation(KEY, 40);
            assertThat(storage.total().bytes()).isEqualTo(40);
            when(storage.objectStorage().deleteAll(anyCollection())).thenAnswer(invocation -> {
                assertThat(CompletableFuture.supplyAsync(() -> storage.hasFile(KEY) || storage.hasReservation(KEY)).join()).isFalse();
                return Set.of();
            });

            storage.deletion().delete(storage.server(), List.of(KEY));

            assertThat(storage.total().bytes()).isZero();
            verify(storage.objectStorage()).deleteAll(List.of(KEY));
            verify(storage.listener()).onStoredObjectsDeleted(storage.server(), List.of(KEY));
        }
    }

    @SqlContractTest
    void theFileGoesWithTheWriteOfItsCaller(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 40);

            storage.database().unitOfWork().write(() -> {
                storage.deletion().deleteWithUnit(storage.server(), List.of(KEY));
                verify(storage.objectStorage(), never()).deleteAll(anyCollection());
            });

            assertThat(storage.hasFile(KEY)).isFalse();
            verify(storage.objectStorage()).deleteAll(List.of(KEY));
        }
    }

    @SqlContractTest
    void aCallerThatRollsBackKeepsTheRecordAndTheObject(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 40);

            assertThatThrownBy(() -> storage.database().unitOfWork().write(() -> {
                storage.deletion().deleteWithUnit(storage.server(), List.of(KEY));
                throw new IllegalStateException("the write of the caller failed");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(storage.hasFile(KEY)).isTrue();
            verify(storage.objectStorage(), never()).deleteAll(anyCollection());
        }
    }

    @SqlContractTest
    void deletingWithAUnitNeedsARunningWriteUnlessThereIsNothingToDelete(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 40);

            storage.deletion().deleteWithUnit(storage.server(), List.of());
            assertThatThrownBy(() -> storage.deletion().deleteWithUnit(storage.server(), List.of(KEY)))
                .isInstanceOf(IllegalStateException.class);

            assertThat(storage.hasFile(KEY)).isTrue();
        }
    }

    @SqlContractTest
    void anObjectThatCouldNotBeDeletedIsRetriedByTheSettleRun(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 40);
            storage.file(OTHER_KEY, 2);
            when(storage.objectStorage().deleteAll(anyCollection())).thenReturn(Set.of(KEY));

            storage.deletion().delete(storage.server(), List.of(KEY, OTHER_KEY));

            assertThat(storage.hasFile(KEY)).isFalse();
            assertThat(storage.reservations().find(KEY)).contains(new StorageReservation(KEY, 40, true,
                StorageContractFixture.START.plus(StorageDeletionService.MIN_SETTLE_RETRY), StorageContractFixture.START,
                UploadOrigin.AUTHENTICATED));
            assertThat(storage.hasReservation(OTHER_KEY)).isFalse();
            verify(storage.listener()).onStoredObjectsDeleted(storage.server(), List.of(OTHER_KEY));

            Instant retry = StorageContractFixture.START.plus(StorageDeletionService.MIN_SETTLE_RETRY).plusMillis(1);
            assertThat(storage.reservations().findSettleableKeys(retry, Instant.EPOCH, 10)).containsExactly(KEY);
            assertThat(storage.deletion().settle(storage.server(), KEY)).isEqualTo(SettleOutcome.ABANDONED);

            assertThat(storage.hasReservation(KEY)).isFalse();
            verify(storage.objectStorage()).delete(KEY);
            verify(storage.listener()).onStoredObjectsDeleted(storage.server(), List.of(KEY));
        }
    }

    @SqlContractTest
    void aFailingListenerDoesNotFailTheDeletion(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 1);
            doThrow(new IllegalStateException("down")).when(storage.listener()).onStoredObjectsDeleted(any(), anyCollection());

            storage.deletion().delete(storage.server(), List.of(KEY));

            assertThat(storage.hasFile(KEY)).isFalse();
            verify(storage.objectStorage()).deleteAll(List.of(KEY));
        }
    }

    @SqlContractTest
    void discardReleasesTheReservationOnlyAfterTheObjectIsGone(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.reservation(KEY, 10);
            when(storage.objectStorage().delete(KEY)).thenReturn(false);

            storage.deletion().discard(storage.server(), KEY);
            assertThat(storage.hasReservation(KEY)).isTrue();

            when(storage.objectStorage().delete(KEY)).thenReturn(true);

            storage.deletion().discard(storage.server(), KEY);
            assertThat(storage.hasReservation(KEY)).isFalse();
        }
    }

    @SqlContractTest
    void discardKeepsTheObjectOfARecordedFile(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 10);

            storage.deletion().discard(storage.server(), KEY);

            assertThat(storage.hasFile(KEY)).isTrue();
            verify(storage.objectStorage(), never()).delete(any());
        }
    }

    @SqlContractTest
    void settlingAReservationClaimedByAConfirmationKeepsTheObject(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            assertThat(storage.deletion().settle(storage.server(), KEY)).isEqualTo(SettleOutcome.CONFIRMED);
            verify(storage.objectStorage(), never()).delete(any());
        }
    }

    @SqlContractTest
    void settlingAReservationOfARecordedFileKeepsTheObjectAndDropsTheReservation(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.file(KEY, 1);
            storage.reservation(KEY, 1);

            assertThat(storage.deletion().settle(storage.server(), KEY)).isEqualTo(SettleOutcome.CONFIRMED);
            assertThat(storage.hasFile(KEY)).isTrue();
            assertThat(storage.hasReservation(KEY)).isFalse();
            verify(storage.objectStorage(), never()).delete(any());
        }
    }

    @SqlContractTest
    void settlingAnAbandonedUploadDeletesItsObjectAndNotifiesListeners(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory, new RetryInjection())) {
            storage.reservation(KEY, 10);

            assertThat(storage.deletion().settle(storage.server(), KEY)).isEqualTo(SettleOutcome.ABANDONED);
            assertThat(storage.hasReservation(KEY)).isFalse();
            verify(storage.objectStorage()).delete(KEY);
            verify(storage.listener()).onStoredObjectsDeleted(storage.server(), List.of(KEY));
        }
    }

    @SqlContractTest
    void anAbandonedObjectThatCannotBeDeletedStaysReservedForTheNextRun(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.reservation(KEY, 10);
            when(storage.objectStorage().delete(KEY)).thenReturn(false);

            assertThat(storage.deletion().settle(storage.server(), KEY)).isEqualTo(SettleOutcome.RETAINED);
            assertThat(storage.reservations().sumReserved().total()).isEqualTo(10);
            verify(storage.listener(), never()).onStoredObjectsDeleted(any(), anyCollection());
        }
    }

    @SqlContractTest
    void aRetainedReservationIsPushedBackAndNoLongerCountsAsAnUploadInFlight(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            storage.reservation(KEY, 10);
            storage.database().clock().advance(Duration.ofHours(2));
            Instant failedAt = storage.database().clock().instant();
            when(storage.objectStorage().delete(KEY)).thenReturn(false);

            assertThat(storage.deletion().settle(storage.server(), KEY)).isEqualTo(SettleOutcome.RETAINED);

            assertThat(storage.reservations().findSettleableKeys(failedAt.plusSeconds(1), Instant.EPOCH, 10)).isEmpty();
            assertThat(storage.reservations().findSettleableKeys(failedAt.plus(Duration.ofHours(2)).plusSeconds(1), Instant.EPOCH, 10))
                .containsExactly(KEY);
            assertThat(storage.reservations().anyCreatedBefore(StorageContractFixture.START.plusSeconds(1))).isFalse();
            assertThat(storage.reservations().claim(KEY)).get()
                .extracting(StorageReservation::settleAfter, StorageReservation::createdAt)
                .containsExactly(failedAt.plus(Duration.ofHours(2)), StorageContractFixture.START);
        }
    }

    @SqlContractTest
    void theSettleRetryDelayIsBetweenTenMinutesAndOneDay(DialectTarget target) {
        try (StorageContractFixture storage = StorageContractFixture.start(target, directory)) {
            when(storage.objectStorage().delete(any())).thenReturn(false);
            storage.reservation(KEY, 10);
            storage.reservation(KEY + ".old", 10);
            storage.database().clock().advance(Duration.ofSeconds(61));
            Instant youngFailure = storage.database().clock().instant();
            storage.deletion().settle(storage.server(), KEY);
            storage.database().clock().advance(Duration.ofDays(30));
            Instant oldFailure = storage.database().clock().instant();
            storage.deletion().settle(storage.server(), KEY + ".old");

            assertThat(storage.reservations().claim(KEY)).get().extracting(StorageReservation::settleAfter)
                .isEqualTo(youngFailure.plus(StorageDeletionService.MIN_SETTLE_RETRY));
            assertThat(storage.reservations().claim(KEY + ".old")).get().extracting(StorageReservation::settleAfter)
                .isEqualTo(oldFailure.plus(StorageDeletionService.MAX_SETTLE_RETRY));
        }
    }
}
