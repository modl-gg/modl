package gg.modl.backend.storage.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.storage.StorageProperties;
import gg.modl.backend.storage.StorageType;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StorageBackendSettingsTest {
    @Test
    void aManagedTypeDoesNotHideFilesInTheBucketChosenInThePanel() {
        StorageBackendSettings inTheBucket =
            new StorageBackendSettings(StorageType.S3, null, StorageProperties.S3.EMPTY, List.of(), List.of());
        StorageBackendSettings leavingTheFolder =
            new StorageBackendSettings(StorageType.LOCAL, StorageType.S3, StorageProperties.S3.EMPTY, List.of(), List.of());

        assertThat(inTheBucket.holdsEveryUploadInTheLocalFolder(Optional.of(StorageType.LOCAL))).isFalse();
        assertThat(leavingTheFolder.holdsEveryUploadInTheLocalFolder(Optional.of(StorageType.LOCAL))).isFalse();
        assertThat(StorageBackendSettings.DEFAULTS.holdsEveryUploadInTheLocalFolder(Optional.of(StorageType.LOCAL))).isTrue();
        assertThat(StorageBackendSettings.DEFAULTS.holdsEveryUploadInTheLocalFolder(Optional.of(StorageType.S3))).isFalse();
    }

    private static final String SECRET_KEY = "s3-secret-value-91b2";
    private static final StorageProperties.S3 CONNECTION = new StorageProperties.S3("https://s3.example.com", "eu-1", "modl", "AKID",
        SECRET_KEY, null);

    @Test
    void aFreshInstallationStoresEverythingLocally() {
        assertThat(StorageBackendSettings.DEFAULTS.holdsEveryUploadInTheLocalFolder(Optional.empty())).isTrue();
        assertThat(StorageBackendSettings.DEFAULTS.usesS3()).isFalse();
    }

    @Test
    void aMoveInProgressMeansTheLocalFolderIsIncomplete() {
        StorageBackendSettings moving = StorageBackendSettings.DEFAULTS.withS3(CONNECTION).migrating(StorageType.LOCAL, StorageType.S3);

        assertThat(moving.holdsEveryUploadInTheLocalFolder(Optional.empty())).isFalse();
        assertThat(moving.usesS3()).isTrue();
    }

    @Test
    void finishingAMoveOutOfS3RemembersTheBucketForOldLinks() {
        StorageBackendSettings moving = new StorageBackendSettings(StorageType.S3, StorageType.LOCAL, CONNECTION, null, null);

        StorageBackendSettings moved = moving.migrated(CONNECTION.publicBaseUrl());

        assertThat(moved.active()).isEqualTo(StorageType.LOCAL);
        assertThat(moved.migrationTarget()).isEmpty();
        assertThat(moved.formerPublicBaseUrls()).containsExactly("https://s3.example.com/modl");
    }

    @Test
    void finishingAMoveRemembersWhereTheOldCopiesAre() {
        StorageBackendSettings moved = new StorageBackendSettings(StorageType.S3, StorageType.LOCAL, CONNECTION, null, null).migrated(null);

        assertThat(moved.oldCopies()).containsExactly(new StorageBackendAddress(StorageType.S3, CONNECTION));
        assertThat(moved.migrating(StorageType.LOCAL, StorageType.S3).migrated(null).oldCopies())
            .containsExactly(new StorageBackendAddress(StorageType.LOCAL, null));
    }

    @Test
    void removedOldCopiesAreForgotten() {
        StorageBackendSettings moved = new StorageBackendSettings(StorageType.S3, StorageType.LOCAL, CONNECTION, null, null).migrated(null);

        assertThat(moved.withoutOldCopy(new StorageBackendAddress(StorageType.S3, CONNECTION)).oldCopies()).isEmpty();
    }

    @Test
    void aBucketWithAnotherRegionTextIsTheSameBucketAndLeavesNoOldCopy() {
        StorageProperties.S3 otherRegionText = new StorageProperties.S3("https://s3.example.com", "auto", "modl", "AKID", SECRET_KEY, null);
        StorageBackendSettings onLocal = new StorageBackendSettings(StorageType.S3, StorageType.LOCAL, CONNECTION, null, null).migrated(null);

        StorageBackendSettings backOnS3 = onLocal.withS3(otherRegionText).migrating(StorageType.LOCAL, StorageType.S3).migrated(null);

        assertThat(backOnS3.oldCopies()).containsExactly(new StorageBackendAddress(StorageType.LOCAL, null));
    }

    @Test
    void newKeysReachTheOldCopyInTheSameBucketOnly() {
        StorageProperties.S3 otherBucket = new StorageProperties.S3("https://s3.example.com", "eu-1", "archive", "AKID", SECRET_KEY, null);
        StorageBackendSettings settings = new StorageBackendSettings(StorageType.LOCAL, null, CONNECTION, null, List.of(
            new StorageBackendAddress(StorageType.S3, CONNECTION), new StorageBackendAddress(StorageType.S3, otherBucket)));
        StorageProperties.S3 rotated = CONNECTION.withSecretKey("rotated");

        assertThat(settings.withS3(rotated).oldCopies()).containsExactly(new StorageBackendAddress(StorageType.S3, rotated),
            new StorageBackendAddress(StorageType.S3, otherBucket));
    }

    @Test
    void aStoredSecretIsReusedOnlyForTheSameAccountAtTheSameBucket() {
        StorageProperties.S3 sameAccount = new StorageProperties.S3("https://s3.example.com", "eu-2", "modl", "AKID", null, "https://cdn");
        StorageProperties.S3 otherEndpoint = new StorageProperties.S3("https://evil.example.com", "eu-1", "modl", "AKID", null, null);
        StorageProperties.S3 otherBucket = new StorageProperties.S3("https://s3.example.com", "eu-1", "other", "AKID", null, null);

        assertThat(sameAccount.sameAccountAt(CONNECTION)).isTrue();
        assertThat(otherEndpoint.sameAccountAt(CONNECTION)).isFalse();
        assertThat(otherBucket.sameAccountAt(CONNECTION)).isFalse();
    }

    @Test
    void aNewPublicUrlForTheBucketInUseRemembersThePreviousBase() {
        StorageBackendSettings inUse = new StorageBackendSettings(StorageType.S3, null, CONNECTION, null, null);
        StorageProperties.S3 behindCdn = new StorageProperties.S3("https://s3.example.com", "eu-1", "modl", "AKID", SECRET_KEY,
            "https://cdn.example.com/files");

        StorageBackendSettings saved = inUse.withS3(behindCdn).withS3(behindCdn);

        assertThat(saved.formerPublicBaseUrls()).containsExactly("https://s3.example.com/modl");
    }

    @Test
    void aBucketThatHoldsNoFilesLeavesNoFormerBase() {
        StorageProperties.S3 behindCdn = new StorageProperties.S3("https://s3.example.com", "eu-1", "modl", "AKID", SECRET_KEY,
            "https://cdn.example.com/files");

        assertThat(StorageBackendSettings.DEFAULTS.withS3(CONNECTION).withS3(behindCdn).formerPublicBaseUrls()).isEmpty();
    }

    @Test
    void theRememberedBucketsAreBounded() {
        StorageBackendSettings settings = StorageBackendSettings.DEFAULTS;
        for (int bucket = 0; bucket < 20; bucket++) {
            settings = settings.migrating(StorageType.S3, StorageType.LOCAL).migrated("https://cdn" + bucket + ".example.com");
        }

        assertThat(settings.formerPublicBaseUrls()).hasSize(StorageBackendSettings.MAX_FORMER_PUBLIC_BASE_URLS)
            .first().isEqualTo("https://cdn19.example.com");
    }

    @Test
    void theSecretKeyNeverAppearsInLogs() {
        assertThat(CONNECTION.toString()).doesNotContain(SECRET_KEY).doesNotContain("AKID");
    }

    @Test
    void s3SettingsAreValidatedBeforeTheyAreUsed() {
        assertThatThrownBy(() -> S3Addresses.requireValid(new StorageProperties.S3("ftp://s3.example.com", null, "b", "k", "s", null)))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> S3Addresses.requireValid(
            new StorageProperties.S3("https://user:pass@s3.example.com", null, "b", "k", "s", null)))
            .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> S3Addresses.requireValid(new StorageProperties.S3(null, null, "bad bucket", "k", "s", null)))
            .isInstanceOf(ValidationException.class);
        S3Addresses.requireValid(CONNECTION);
    }
}
