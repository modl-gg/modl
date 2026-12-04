package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.startup.StartRefusedException;
import gg.modl.backend.instance.InstanceSecretsService;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.local.LocalObjectStorage;
import gg.modl.backend.storage.local.UploadSigner;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfiguredStorageOwnershipTest {
    private static final StorageProperties CONFIGURED_S3 = new StorageProperties(StorageType.S3, StorageProperties.S3.EMPTY);
    private static final StorageProperties CHOSEN_IN_PANEL = new StorageProperties(null, StorageProperties.S3.EMPTY);

    @TempDir
    Path root;

    private final OperatorNotice notice = mock(OperatorNotice.class);
    private ObjectStorage bucket;

    @BeforeEach
    void setUp() {
        bucket = new LocalObjectStorage(root, new UploadSigner(() -> "signing-key"), Clock.systemUTC());
    }

    @Test
    void storageSetByConfigurationThatAnotherInstallationOwnsRefusesTheStart() {
        new StorageOwnerMarker(secrets("installation-a")).claim(bucket);
        ConfiguredStorageOwnership guard = guard(CONFIGURED_S3, bucket, "installation-b");

        assertThatThrownBy(guard::afterSingletonsInstantiated)
            .isInstanceOf(StartRefusedException.class)
            .hasMessageStartingWith(ConfiguredStorageOwnership.REFUSAL_PREFIX)
            .hasMessageContaining("another modl installation");
        verify(notice).publish(eq("modl cannot start: {}."), contains("MODL_STORAGE"));
    }

    @Test
    void storageSetByConfigurationThatHoldsUnmarkedFilesRefusesTheStart() {
        bucket.write(StorageNamespace.NAME + "/tickets/T-1/a.png", new ByteArrayInputStream(new byte[] {1}), 1, "image/png");

        assertThatThrownBy(guard(CONFIGURED_S3, bucket, "installation-b")::afterSingletonsInstantiated)
            .isInstanceOf(StartRefusedException.class)
            .hasMessageContaining("no ownership marker");
    }

    @Test
    void freshStorageSetByConfigurationStartsAndIsMarkedOnlyOnceTheStartCommits() {
        assertThatCode(guard(CONFIGURED_S3, bucket, "installation-b")::afterSingletonsInstantiated).doesNotThrowAnyException();

        assertThat(bucket.readOwnershipMarker(StorageNamespace.NAME)).isEmpty();
        verifyNoInteractions(notice);
    }

    @Test
    void storageItsOwnerSetByConfigurationStarts() {
        new StorageOwnerMarker(secrets("installation-a")).claim(bucket);

        assertThatCode(guard(CONFIGURED_S3, bucket, "installation-a")::afterSingletonsInstantiated).doesNotThrowAnyException();
        verifyNoInteractions(notice);
    }

    @Test
    void storageChosenInThePanelIsNotCheckedBeforeTheStart() {
        ObjectStorage chosen = mock(ObjectStorage.class);

        guard(CHOSEN_IN_PANEL, chosen, "installation-a").afterSingletonsInstantiated();

        verifyNoInteractions(chosen, notice);
    }

    @Test
    void storageThatDoesNotAnswerDoesNotStopTheStart() {
        ObjectStorage unreachable = mock(ObjectStorage.class);
        when(unreachable.readOwnershipMarker(StorageNamespace.NAME)).thenThrow(new IllegalStateException("connection refused"));

        assertThatCode(guard(CONFIGURED_S3, unreachable, "installation-a")::afterSingletonsInstantiated).doesNotThrowAnyException();
        verifyNoInteractions(notice);
    }

    private ConfiguredStorageOwnership guard(StorageProperties environment, ObjectStorage storage, String signingKey) {
        return new ConfiguredStorageOwnership(environment, () -> storage, new StorageOwnerMarker(secrets(signingKey)), notice);
    }

    private static InstanceSecretsService secrets(String signingKey) {
        InstanceSecretsService secrets = mock(InstanceSecretsService.class);
        when(secrets.storageSigningKey()).thenReturn(signingKey);
        return secrets;
    }
}
