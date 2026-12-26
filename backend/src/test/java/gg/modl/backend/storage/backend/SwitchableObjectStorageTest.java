package gg.modl.backend.storage.backend;

import static gg.modl.backend.storage.backend.StorageTestBackends.put;
import static gg.modl.backend.storage.backend.StorageTestBackends.read;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StorageUnavailableException;
import gg.modl.backend.storage.StorageUnreachableException;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.local.LocalObjectStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.core.exception.SdkClientException;

class SwitchableObjectStorageTest {
    private static final String OLD_KEY = StorageNamespace.KEY_PREFIX + "tickets/T-1/old.txt";
    private static final String NEW_KEY = StorageNamespace.KEY_PREFIX + "tickets/T-2/new.txt";

    @TempDir
    Path sourceRoot;
    @TempDir
    Path targetRoot;

    private LocalObjectStorage source;
    private LocalObjectStorage target;
    private SwitchableObjectStorage storage;

    @BeforeEach
    void setUp() {
        source = StorageTestBackends.local(sourceRoot);
        target = StorageTestBackends.local(targetRoot);
        put(source, OLD_KEY, "old");
        storage = new SwitchableObjectStorage(new StorageRoute.Stable(StorageType.LOCAL, source));
    }

    @Test
    void aStableRoutePassesEverythingToItsBackend() {
        put(storage, NEW_KEY, "new");

        assertThat(source.exists(NEW_KEY)).isTrue();
        assertThat(storage.writesToLocalDisk()).isTrue();
    }

    @Test
    void aReplayHasNoPublicStorageUrlOnAnyBackend() {
        String replay = StorageNamespace.KEY_PREFIX + MediaCategory.REPLAY.writeFolder() + "/r1.modlreplay";

        assertThatThrownBy(() -> storage.publicUrl(replay)).isInstanceOf(IllegalArgumentException.class);
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, target));
        assertThatThrownBy(() -> storage.publicUrl(replay)).isInstanceOf(IllegalArgumentException.class);
        assertThat(storage.publicUrl(NEW_KEY)).endsWith(NEW_KEY);
    }

    @Test
    void aStoredReplayIsNeverServedAndOtherFilesAreServedFromTheirHolder() {
        String replay = StorageNamespace.KEY_PREFIX + MediaCategory.REPLAY.writeFolder() + "/r1.modlreplay";
        put(source, replay, "replay");

        assertThat(storage.serve(replay)).isEqualTo(new ServedObject.Missing());
        assertThat(storage.serve(OLD_KEY)).isInstanceOfSatisfying(ServedObject.LocalFile.class,
            file -> assertThat(file.metadata().key()).isEqualTo(OLD_KEY));
        assertThat(storage.serve(NEW_KEY)).isEqualTo(new ServedObject.Missing());
    }

    @Test
    void whileMigratingNewFilesGoToTheTargetAndOldOnesAreStillServed() {
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, target));

        put(storage, NEW_KEY, "new");

        assertThat(target.exists(NEW_KEY)).isTrue();
        assertThat(source.exists(NEW_KEY)).isFalse();
        assertThat(read(storage, OLD_KEY)).isEqualTo("old");
        assertThat(storage.stat(OLD_KEY)).isPresent();
        assertThat(storage.writesToLocalDisk()).isFalse();
    }

    @Test
    void aFileIsServedFromTheTargetOnceItWasCopied() {
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, target));
        put(target, OLD_KEY, "copied");

        assertThat(read(storage, OLD_KEY)).isEqualTo("copied");
    }

    @Test
    void deletesReachBothBackendsWhileMigrating() {
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, target));
        put(target, OLD_KEY, "copied");

        assertThat(storage.deleteAll(List.of(OLD_KEY))).isEmpty();

        assertThat(source.exists(OLD_KEY)).isFalse();
        assertThat(target.exists(OLD_KEY)).isFalse();
    }

    @Test
    void listingCoversBothBackendsWhileMigrating() {
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, target));
        put(storage, NEW_KEY, "new");

        try (Stream<ListedObject> listed = storage.list(StorageNamespace.KEY_PREFIX)) {
            assertThat(listed.map(ListedObject::key).distinct()).containsExactlyInAnyOrder(OLD_KEY, NEW_KEY);
        }
    }

    @Test
    void aDeleteAfterAFinishedMoveAlsoRemovesTheOldCopy() {
        put(target, OLD_KEY, "copied");
        storage.use(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(), List.of(source)));

        assertThat(storage.deleteAll(List.of(OLD_KEY))).isEmpty();

        assertThat(target.exists(OLD_KEY)).isFalse();
        assertThat(source.exists(OLD_KEY)).isFalse();
    }

    @Test
    void oldCopiesAreNeverServed() {
        storage.use(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(), List.of(source)));

        assertThat(storage.stat(OLD_KEY)).isEmpty();
        assertThat(storage.exists(OLD_KEY)).isFalse();
    }

    @Test
    void filesLeftInThePanelChosenStorageStayReadableWhenTheEnvironmentPicksAnother() {
        storage.use(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(source), List.of()));
        put(storage, NEW_KEY, "new");

        assertThat(read(storage, OLD_KEY)).isEqualTo("old");
        assertThat(target.exists(NEW_KEY)).isTrue();
        assertThat(source.exists(NEW_KEY)).isFalse();
    }

    @Test
    void theNewStorageIsDeletedFromLastSoACopyInFlightCannotOutliveTheDelete() {
        StorageRoute.Migrating migrating = new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, target);

        assertThat(migrating.deletionOrder()).containsExactly(source, target);
        assertThat(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(), List.of(source)).deletionOrder())
            .containsExactly(source, target);
    }

    @Test
    void anOldCopyThatCannotDeleteDoesNotHoldBackTheDelete() {
        ObjectStorage unreachable = mock(ObjectStorage.class);
        when(unreachable.deleteAll(any())).thenAnswer(invocation -> Set.copyOf(invocation.<Collection<String>>getArgument(0)));
        put(target, OLD_KEY, "copied");
        storage.use(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(), List.of(unreachable)));

        assertThat(storage.deleteAll(List.of(OLD_KEY))).isEmpty();

        verify(unreachable).deleteAll(List.of(OLD_KEY));
        assertThat(target.exists(OLD_KEY)).isFalse();
    }

    @Test
    void anOldCopyThatDoesNotAnswerIsLeftAloneUntilThePauseEnds() {
        AtomicLong nanos = new AtomicLong();
        ObjectStorage oldCopy = mock(ObjectStorage.class);
        when(oldCopy.deleteAll(any())).thenThrow(unreachable("Connect timed out"));
        storage = new SwitchableObjectStorage(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(), List.of(oldCopy)),
            new UnansweredBackends(nanos::get));
        put(target, OLD_KEY, "copied");

        assertThat(storage.deleteAll(List.of(OLD_KEY))).isEmpty();
        assertThat(storage.deleteAll(List.of(NEW_KEY))).isEmpty();
        verify(oldCopy, times(1)).deleteAll(any());
        assertThat(target.exists(OLD_KEY)).isFalse();

        nanos.addAndGet(UnansweredBackends.PAUSE.plusSeconds(1).toNanos());
        storage.deleteAll(List.of(NEW_KEY));
        verify(oldCopy, times(2)).deleteAll(any());
    }

    @Test
    void aLiveStorageThatDoesNotAnswerIsTriedEveryTimeAndReportsEveryKey() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.deleteAll(any())).thenThrow(unreachable("Connect timed out"));
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, bucket));

        assertThat(storage.deleteAll(List.of(OLD_KEY, NEW_KEY))).containsExactly(OLD_KEY, NEW_KEY);
        assertThat(storage.deleteAll(List.of(OLD_KEY))).containsExactly(OLD_KEY);

        assertThat(source.exists(OLD_KEY)).isFalse();
        verify(bucket, times(2)).deleteAll(any());
    }

    @Test
    void aLiveBackendThatCannotDeleteStillReportsTheFailure() {
        ObjectStorage failing = mock(ObjectStorage.class);
        when(failing.deleteAll(any())).thenAnswer(invocation -> Set.copyOf(invocation.<Collection<String>>getArgument(0)));
        storage.use(new StorageRoute.Stable(StorageType.S3, failing, List.of(), List.of(source)));

        assertThat(storage.deleteAll(List.of(OLD_KEY))).containsExactly(OLD_KEY);
        assertThat(source.exists(OLD_KEY)).isFalse();
    }

    @Test
    void everyBackendLinksThroughTheStorageRoute() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        storage.use(new StorageRoute.Stable(StorageType.S3, bucket));

        assertThat(storage.publicUrl(NEW_KEY)).isEqualTo(StoredObjectRoute.of(NEW_KEY));
        assertThat(storage.keyFromPublicUrl(StoredObjectRoute.of(OLD_KEY))).contains(OLD_KEY);
        verify(bucket, never()).publicUrl(any());
    }

    @Test
    void theHolderIsNeverAnOldCopy() {
        storage.use(new StorageRoute.Stable(StorageType.LOCAL, target, List.of(), List.of(source)));

        assertThat(storage.holderOf(OLD_KEY)).isSameAs(target);
    }

    @Test
    void whileTheNewStorageDoesNotAnswerFilesStillInTheOldOneAreServedFromIt() {
        ObjectStorage bucket = unreachableBucket();
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, bucket));

        assertThat(storage.serve(OLD_KEY)).isInstanceOfSatisfying(ServedObject.LocalFile.class,
            file -> assertThat(file.metadata().key()).isEqualTo(OLD_KEY));
        assertThat(read(storage, OLD_KEY)).isEqualTo("old");
        assertThat(storage.stat(OLD_KEY)).isPresent();
        assertThat(storage.exists(OLD_KEY)).isTrue();
    }

    @Test
    void aStorageThatDidNotAnswerIsSkippedUntilThePauseEnds() {
        AtomicLong nanos = new AtomicLong();
        ObjectStorage bucket = unreachableBucket();
        storage = new SwitchableObjectStorage(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, bucket),
            new UnansweredBackends(nanos::get));

        storage.serve(OLD_KEY);
        storage.serve(OLD_KEY);
        storage.stat(OLD_KEY);
        verify(bucket, times(1)).stat(OLD_KEY);

        nanos.addAndGet(UnansweredBackends.PAUSE.plusSeconds(1).toNanos());
        assertThat(storage.stat(OLD_KEY)).isPresent();
        verify(bucket, times(2)).stat(OLD_KEY);
    }

    @Test
    void aFileThatOnlyTheUnansweredStorageMayHoldIsUnavailableRatherThanMissing() {
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, unreachableBucket()));

        assertThatThrownBy(() -> storage.serve(NEW_KEY)).isInstanceOf(StorageUnavailableException.class);
        assertThatThrownBy(() -> storage.stat(NEW_KEY)).isInstanceOf(StorageUnavailableException.class);
    }

    @Test
    void aLocatedHolderThatStopsAnsweringFallsBackToTheOldStorage() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.stat(OLD_KEY)).thenReturn(Optional.of(new StoredObject(OLD_KEY, 3, "text/plain", Instant.EPOCH)));
        when(bucket.read(OLD_KEY)).thenThrow(unreachable("Connect timed out"));
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, bucket));

        assertThatThrownBy(() -> read(storage, OLD_KEY)).isInstanceOf(StorageUnavailableException.class);
        assertThat(read(storage, OLD_KEY)).isEqualTo("old");
    }

    @Test
    void aFailureOfOneFileNeverPausesTheStorage() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.stat(any())).thenReturn(Optional.empty());
        when(bucket.stat(NEW_KEY)).thenThrow(new UncheckedIOException(new IOException("Not a directory")));
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, bucket));

        assertThatThrownBy(() -> storage.stat(NEW_KEY)).isInstanceOf(UncheckedIOException.class);
        assertThat(storage.stat(OLD_KEY)).isPresent();
        verify(bucket).stat(OLD_KEY);
    }

    @Test
    void aReadFailureOfOneFileNeverPausesTheStorage() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.stat(OLD_KEY)).thenReturn(Optional.of(new StoredObject(OLD_KEY, 3, "text/plain", Instant.EPOCH)));
        when(bucket.read(OLD_KEY)).thenThrow(new UncheckedIOException(new IOException("Access denied")));
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.S3, bucket));

        assertThatThrownBy(() -> read(storage, OLD_KEY)).isInstanceOf(UncheckedIOException.class);
        assertThat(storage.stat(OLD_KEY)).isPresent();
        verify(bucket, times(2)).stat(OLD_KEY);
    }

    @Test
    void aMissingFileIsStillMissingWhenEveryStorageAnswers() {
        storage.use(new StorageRoute.Migrating(StorageType.LOCAL, source, StorageType.LOCAL, target));

        assertThat(storage.serve(NEW_KEY)).isEqualTo(new ServedObject.Missing());
        assertThat(storage.stat(NEW_KEY)).isEmpty();
    }

    private static ObjectStorage unreachableBucket() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.stat(any())).thenThrow(unreachable("Connect to http://minio:19000 failed: Connect timed out"));
        return bucket;
    }

    private static StorageUnreachableException unreachable(String problem) {
        return new StorageUnreachableException("The S3 endpoint could not be reached: " + problem, SdkClientException.create(problem));
    }

    @Test
    void linksOfAFormerBucketStillResolveToTheirKey() {
        storage.recognizeFormerUrls(List.of(new FormerPublicBase("https://cdn.example.com/media")));

        assertThat(storage.keyFromPublicUrl("https://cdn.example.com/media/" + OLD_KEY)).contains(OLD_KEY);
        assertThat(storage.keyFromPublicUrl("https://cdn.example.com/media/" + OLD_KEY + "?x=1")).isEmpty();
        assertThat(storage.keyFromPublicUrl("https://other.example.com/media/" + OLD_KEY)).isEmpty();
    }
}
