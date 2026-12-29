package gg.modl.update.release;

import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseArtifactTest {
    private static final ReleaseVersion VERSION = ReleaseVersion.parse("3.0.0");
    private static final String SHA256 = "ab".repeat(32);

    @Test
    void aPinnedArtifactIsNamedAfterItsKindAndVersion() {
        ReleaseArtifact pinned = ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, SHA256, 42);

        assertEquals("modl-embedded-3.0.0.zip", pinned.file());
        assertEquals(SHA256, pinned.sha256());
        assertEquals(42, pinned.size());
    }

    @Test
    void aPinWithAnInvalidHashOrSizeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, "AB".repeat(32), 42));
        assertThrows(IllegalArgumentException.class, () -> ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, SHA256, 0));
        assertThrows(IllegalArgumentException.class,
            () -> ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, SHA256, ReleaseArtifact.MAX_SIZE + 1));
    }

    @Test
    void artifactsAreEqualOnlyWithTheSameFileHashAndSize() {
        ReleaseArtifact pinned = ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, SHA256, 42);

        assertEquals(pinned, ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, SHA256, 42));
        assertNotEquals(pinned, ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, SHA256, 43));
        assertNotEquals(pinned, ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, ReleaseVersion.parse("3.0.1"), SHA256, 42));
        assertNotEquals(pinned, ReleaseArtifact.pinned(ArtifactKind.EMBEDDED, VERSION, "cd".repeat(32), 42));
    }

    @Test
    void aKindRecognisesItsFileOfAnyVersionOnly() {
        assertTrue(ArtifactKind.EMBEDDED.namesSomeVersion("modl-embedded-3.0.1-rc.1.zip"));
        assertFalse(ArtifactKind.EMBEDDED.namesSomeVersion("modl-embedded-3.0.1.zip.part"));
        assertFalse(ArtifactKind.EMBEDDED.namesSomeVersion("modl-embedded-.zip"));
        assertFalse(ArtifactKind.PLUGIN.namesSomeVersion("modl-server-3.0.0.jar"));
        assertTrue(ArtifactKind.PLUGIN.namesSomeVersion("modl-3.0.0.jar"));
    }
}
