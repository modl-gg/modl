package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.instance.InstanceSecretsService;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.OwnershipMarker;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.backend.SwitchableStorageFixtures;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.event.EventListener;

class StorageOwnershipTest {
    private static final String NAMESPACE = StorageNamespace.NAME;

    @TempDir
    Path root;

    @TempDir
    Path configuredRoot;

    private final OperatorNotice notice = mock(OperatorNotice.class);
    private ObjectStorage storage;
    private InstanceSecretsService secrets;

    @BeforeEach
    void setUp() {
        storage = new LocalObjectStorage(root, new UploadSigner(() -> "signing-key"), Clock.systemUTC());
        secrets = mock(InstanceSecretsService.class);
        when(secrets.storageSigningKey()).thenReturn("installation-a");
    }

    @Test
    void anEmptyNamespaceIsClaimedOnStartup() {
        ownership(secrets).claimAfterCommit();

        assertThat(storage.readOwnershipMarker(NAMESPACE)).isPresent();
        assertThat(ownership(secrets).verify().isOwned()).isTrue();
    }

    @Test
    void theStartDoesNotWaitForTheClaim() {
        List<Runnable> submitted = new ArrayList<>();
        StorageOwnership ownership = new StorageOwnership(() -> storage, new StorageOwnerMarker(secrets), notice, submitted::add);

        ownership.claimAfterCommit();

        assertThat(storage.readOwnershipMarker(NAMESPACE)).isEmpty();
        assertThat(submitted).hasSize(1);
        submitted.getFirst().run();
        assertThat(storage.readOwnershipMarker(NAMESPACE)).isPresent();
    }

    @Test
    void theMarkerIsWrittenOnlyAfterAnUpdateCommits() throws NoSuchMethodException {
        assertThat(SmartInitializingSingleton.class.isAssignableFrom(StorageOwnership.class)).isFalse();
        assertThat(StorageOwnership.class.getMethod("claimAfterCommit").getAnnotation(EventListener.class).value())
            .containsExactly(InstanceCommittedEvent.class);
        assertThat(storage.readOwnershipMarker(NAMESPACE)).isEmpty();
    }

    @Test
    void aNamespaceClaimedByAnotherInstallationIsRefused() {
        ownership(secrets).claimAfterCommit();
        InstanceSecretsService otherSecrets = mock(InstanceSecretsService.class);
        when(otherSecrets.storageSigningKey()).thenReturn("installation-b");

        StorageOwnerMarker.Verdict verdict = ownership(otherSecrets).verify();

        assertThat(verdict.isOwned()).isFalse();
        assertThat(verdict.refusalReason()).contains("another modl installation");
    }

    @Test
    void anUnmarkedNamespaceWithObjectsIsRefusedAndNotClaimed() {
        storage.write(NAMESPACE + "/tickets/T-1/a.png", new ByteArrayInputStream(new byte[] {1}), 1, "image/png");

        StorageOwnerMarker.Verdict verdict = ownership(secrets).verify();

        assertThat(verdict.isOwned()).isFalse();
        assertThat(verdict.refusalReason()).contains(OwnershipMarker.key(NAMESPACE));
        assertThat(storage.readOwnershipMarker(NAMESPACE)).isEmpty();
    }

    @Test
    void aNamespaceHoldingOnlyALeftoverConnectionProbeIsUnclaimed() {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.list(StorageNamespace.KEY_PREFIX))
            .thenReturn(Stream.of(new ListedObject(StorageNamespace.CONNECTION_PROBE_PREFIX + "probe", 1, Instant.EPOCH)));

        assertThat(new StorageOwnerMarker(secrets).inspect(bucket).isUnclaimed()).isTrue();
    }

    @Test
    void aMarkerAnotherInstallationCreatesBetweenTheCheckAndTheClaimWins() {
        ObjectStorage bucket = racedBucket("foreign-owner");

        StorageOwnerMarker.Verdict verdict = new StorageOwnerMarker(secrets).claim(bucket);

        assertThat(verdict.isOwned()).isFalse();
        assertThat(verdict.refusalReason()).contains("another modl installation");
    }

    @Test
    void aMarkerThisInstallationCreatedConcurrentlyIsOwned() {
        StorageOwnerMarker marker = new StorageOwnerMarker(secrets);
        assertThat(marker.claim(storage).isOwned()).isTrue();
        ObjectStorage bucket = racedBucket(storage.readOwnershipMarker(NAMESPACE).orElseThrow());

        assertThat(marker.claim(bucket).isOwned()).isTrue();
    }

    @Test
    void theStorageUploadsGoToIsMarkedWhileTheStorageChosenInThePanelStillHoldsFiles() {
        ObjectStorage configured = new LocalObjectStorage(configuredRoot, new UploadSigner(() -> "signing-key"), Clock.systemUTC());
        storage.write(NAMESPACE + "/tickets/T-1/a.png", new ByteArrayInputStream(new byte[] {1}), 1, "image/png");
        StorageOwnership ownership = new StorageOwnership(
            SwitchableStorageFixtures.readingAlsoFrom(StorageType.S3, configured, storage), new StorageOwnerMarker(secrets), notice, Runnable::run);

        ownership.claimAfterCommit();

        assertThat(configured.readOwnershipMarker(NAMESPACE)).isPresent();
        assertThat(storage.readOwnershipMarker(NAMESPACE)).isEmpty();
        assertThat(ownership.refusal()).isEmpty();
        verifyNoInteractions(notice);
    }

    @Test
    void aRefusedClaimIsAnnouncedOnceAndKeptForTheStatusReport() {
        ownership(secrets).claimAfterCommit();
        InstanceSecretsService otherSecrets = mock(InstanceSecretsService.class);
        when(otherSecrets.storageSigningKey()).thenReturn("installation-b");
        StorageOwnership other = ownership(otherSecrets);

        other.claimAfterCommit();
        other.verify();

        assertThat(other.refusal()).hasValueSatisfying(reason -> assertThat(reason).contains("another modl installation"));
        verify(notice, times(1)).publish(eq(StorageOwnership.REFUSED_NOTICE), contains("another modl installation"));
    }

    @Test
    void theMarkerIsNeverListedAsAnObject() {
        ownership(secrets).claimAfterCommit();

        assertThat(storage.list(NAMESPACE + "/")).isEmpty();
    }

    private static ObjectStorage racedBucket(String winningOwner) {
        ObjectStorage bucket = mock(ObjectStorage.class);
        when(bucket.readOwnershipMarker(NAMESPACE)).thenReturn(Optional.empty()).thenReturn(Optional.of(winningOwner));
        when(bucket.list(StorageNamespace.KEY_PREFIX)).thenAnswer(invocation -> Stream.empty());
        when(bucket.createOwnershipMarker(eq(NAMESPACE), anyString())).thenReturn(false);
        return bucket;
    }

    private StorageOwnership ownership(InstanceSecretsService instanceSecrets) {
        return new StorageOwnership(() -> storage, new StorageOwnerMarker(instanceSecrets), notice, Runnable::run);
    }
}
