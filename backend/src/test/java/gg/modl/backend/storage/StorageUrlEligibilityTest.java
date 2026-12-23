package gg.modl.backend.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StorageUrlEligibilityTest {
    @Test
    void replayKeysAreNeverServedHoweverTheyAreSpelled() {
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/replays/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance//replays/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/./replays/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("/modl_instance/replays/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/REPLAYS/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/evidence/../replays/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/replay/abc.modlreplay")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/Replay/R-1/abc.modlreplay")).isFalse();
    }

    @Test
    void keysOutsideTheNamespaceAreNeverServed() {
        assertThat(StorageUrlEligibility.servedByStorageUrl("elsewhere/evidence/abc.png")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("MODL_INSTANCE/replays/abc.modlreplay")).isFalse();
    }

    @Test
    void keysThatAreNotCanonicalAreNeverServed() {
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/./evidence/abc.png")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance//evidence/abc.png")).isFalse();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/evidence/")).isFalse();
    }

    @Test
    void otherFoldersAreServed() {
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/evidence/abc.png")).isTrue();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/icons_panel/icon.png")).isTrue();
        assertThat(StorageUrlEligibility.servedByStorageUrl("modl_instance/evidence/replays/abc.png")).isTrue();
    }
}
