package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.connection.config.ConnectionYaml;
import gg.modl.minecraft.core.embedded.payload.VerifiedArchive;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.concurrent.CancellationException;

import static gg.modl.minecraft.core.embedded.EmbeddedReleases.NEXT_PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PATCH;
import static gg.modl.minecraft.core.embedded.EmbeddedReleases.PLUGIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseArtifactsTest {
    private static final String ARCHIVE = EmbeddedReleases.archiveName(PLUGIN);
    private static final ReleaseKeys NO_KEYS = ReleaseKeys.parse("");

    @TempDir
    Path temp;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private EmbeddedServerPaths paths;
    private EmbeddedReleases releases;
    private ReleaseMirrorFixture mirror;
    private Path ownArchive;

    @BeforeEach
    void pinThePluginRelease() throws Exception {
        paths = EmbeddedServerPaths.forPluginDataFolder(temp.resolve("modl"));
        releases = new EmbeddedReleases(temp.resolve("work"), paths, logger);
        mirror = ReleaseMirrorFixture.start();
        ownArchive = releases.files().versionDirectory(PLUGIN).resolve(ARCHIVE);
    }

    @AfterEach
    void stopMirror() throws IOException {
        mirror.close();
        releases.close();
    }

    @Test
    void aDroppedInArchiveStartsWithoutAnyDownload() throws Exception {
        releases.dropInBase();

        try (VerifiedArchive opened = artifacts(NO_KEYS).pinned(ReleaseArtifactsTest::neverCancelled)) {
            assertEquals(PLUGIN.toString(), opened.payload().version());
        }
        assertEquals(0, mirror.totalRequests());
    }

    @Test
    void theFirstStartDownloadsIntoModlsOwnDirectoryAndLaterStartsReuseIt() throws Exception {
        publishPinned();
        ReleaseArtifacts artifacts = artifacts(NO_KEYS);

        artifacts.pinned(ReleaseArtifactsTest::neverCancelled).close();
        artifacts.pinned(ReleaseArtifactsTest::neverCancelled).close();

        assertEquals(1, mirror.requests(PLUGIN.toString(), ARCHIVE));
        assertTrue(Files.isRegularFile(ownArchive));
        assertFalse(Files.exists(paths.getServerDirectory().resolve(ARCHIVE)));
        assertTrue(logger.infos().stream().anyMatch(line -> line.startsWith("Downloading the built-in panel (" + ARCHIVE)
                && line.contains(mirror.baseUrl() + "/download/v3.0.0/" + ARCHIVE)), logger.infos().toString());
    }

    @Test
    void aDamagedOwnDownloadIsDeletedAndDownloadedAgain() throws Exception {
        publishPinned();
        Files.createDirectories(ownArchive.getParent());
        Files.write(ownArchive, new byte[] {1, 2, 3});

        artifacts(NO_KEYS).pinned(ReleaseArtifactsTest::neverCancelled).close();

        assertEquals(1, mirror.requests(PLUGIN.toString(), ARCHIVE));
        assertTrue(logger.warnings().stream().anyMatch(line -> line.contains(ownArchive + " is damaged")), logger.warnings().toString());
    }

    @Test
    void aDroppedInArchiveThatDoesNotMatchThePinIsRefusedByName() throws Exception {
        publishPinned();
        Path dropIn = releases.dropInBase();
        byte[] tampered = releases.baseArchive().clone();
        tampered[0] ^= 1;
        Files.write(dropIn, tampered);

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts(NO_KEYS).pinned(ReleaseArtifactsTest::neverCancelled));

        assertEquals(FailureClass.INTEGRITY, EmbeddedServerException.classOf(refused));
        assertTrue(refused.getMessage().startsWith(dropIn + " does not match this modl plugin jar"), refused.getMessage());
        assertManualRemedy(refused);
        assertTrue(Files.exists(dropIn));
        assertEquals(0, mirror.totalRequests());
    }

    @Test
    void aTamperedDownloadIsRefusedAndNeverKept() throws Exception {
        byte[] tampered = releases.baseArchive().clone();
        tampered[tampered.length / 2] ^= 1;
        mirror.publish(PLUGIN.toString(), ARCHIVE, tampered);

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts(NO_KEYS).pinned(ReleaseArtifactsTest::neverCancelled));

        assertEquals(FailureClass.INTEGRITY, EmbeddedServerException.classOf(refused));
        assertTrue(refused.getMessage().contains("is not the published file"), refused.getMessage());
        assertManualRemedy(refused);
        assertFalse(Files.exists(ownArchive));
    }

    @Test
    void anUnreachableReleaseNamesTheUrlTheFileAndTheFolder() {
        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts(NO_KEYS).pinned(ReleaseArtifactsTest::neverCancelled));

        assertEquals(FailureClass.ACQUISITION, EmbeddedServerException.classOf(refused));
        assertTrue(refused.getMessage().startsWith("The built-in panel could not download " + ARCHIVE), refused.getMessage());
        assertManualRemedy(refused);
    }

    @Test
    void withReleaseKeysADownloadIsCheckedAgainstTheSignedReleaseWhichIsKept() throws Exception {
        publishPinned();
        mirror.publish(PLUGIN.toString(), SignedRelease.ENVELOPE_FILE, releases.envelope(PLUGIN, releases.baseArchive()));
        ReleaseArtifacts artifacts = artifacts(releases.keys());

        artifacts.pinned(ReleaseArtifactsTest::neverCancelled).close();
        Files.delete(ownArchive);
        artifacts.pinned(ReleaseArtifactsTest::neverCancelled).close();

        assertEquals(1, mirror.requests(PLUGIN.toString(), SignedRelease.ENVELOPE_FILE));
        assertEquals(2, mirror.requests(PLUGIN.toString(), ARCHIVE));
        assertTrue(Files.isRegularFile(releases.files().envelope(PLUGIN)));
    }

    @Test
    void withReleaseKeysASignedReleaseOfOtherBytesStopsTheDownload() throws Exception {
        publishPinned();
        mirror.publish(PLUGIN.toString(), SignedRelease.ENVELOPE_FILE, releases.envelope(PLUGIN, new byte[] {9}));

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts(releases.keys()).pinned(ReleaseArtifactsTest::neverCancelled));

        assertTrue(refused.getMessage().contains("does not list the " + ARCHIVE), refused.getMessage());
        assertEquals(0, mirror.requests(PLUGIN.toString(), ARCHIVE));
    }

    @Test
    void withReleaseKeysAnUnsignedReleaseStopsTheDownload() {
        publishPinned();

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts(releases.keys()).pinned(ReleaseArtifactsTest::neverCancelled));

        assertTrue(refused.getMessage().startsWith("The built-in panel could not download " + SignedRelease.ENVELOPE_FILE),
                refused.getMessage());
        assertManualRemedy(refused);
        assertFalse(refused.getMessage().contains("take " + SignedRelease.ENVELOPE_FILE), refused.getMessage());
        assertEquals(0, mirror.requests(PLUGIN.toString(), ARCHIVE));
    }

    @Test
    void withReleaseKeysADroppedInArchiveNeedsOnlyThePin() throws Exception {
        releases.dropInBase();

        artifacts(releases.keys()).pinned(ReleaseArtifactsTest::neverCancelled).close();

        assertEquals(0, mirror.totalRequests());
    }

    @Test
    void aCancelledStartStopsTheDownload() {
        publishPinned();

        assertThrows(CancellationException.class, () -> artifacts(NO_KEYS).pinned(() -> true));
        assertFalse(Files.exists(ownArchive));
    }

    @Test
    void aStagedReleaseIsVerifiedFromItsOwnFiles() throws Exception {
        releases.publish(PATCH);
        ReleaseArtifacts artifacts = artifacts(releases.keys());

        try (VerifiedArchive opened = artifacts.release(artifacts.signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled),
                ReleaseArtifactsTest::neverCancelled)) {
            assertEquals(PATCH.toString(), opened.payload().version());
        }
        assertEquals(0, mirror.totalRequests());
    }

    @Test
    void aDamagedReleaseFileIsDownloadedAgain() throws Exception {
        releases.publish(PATCH);
        releases.mirror(mirror, PATCH);
        Files.write(releases.files().envelope(PATCH), new byte[] {1});
        ReleaseArtifacts artifacts = artifacts(releases.keys());

        SignedRelease release = artifacts.signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled);

        assertEquals(PATCH, release.version());
        assertEquals(1, mirror.requests(PATCH.toString(), SignedRelease.ENVELOPE_FILE));
    }

    @Test
    void aReleaseFileOfAnotherVersionIsReplaced() throws Exception {
        releases.publish(PATCH);
        releases.publish(NEXT_PATCH);
        releases.mirror(mirror, PATCH);
        Files.copy(releases.files().envelope(NEXT_PATCH), releases.files().envelope(PATCH),
                StandardCopyOption.REPLACE_EXISTING);

        assertEquals(PATCH, artifacts(releases.keys()).signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled).version());
        assertEquals(1, mirror.requests(PATCH.toString(), SignedRelease.ENVELOPE_FILE));
    }

    @Test
    void aReleaseSignedWithAnUnknownKeyIsRefused() throws Exception {
        releases.publish(PATCH);
        EmbeddedReleases stranger = new EmbeddedReleases(temp.resolve("other"), paths, logger);
        try {
            stranger.publish(PATCH);
            stranger.mirror(mirror, PATCH);
            Files.delete(releases.files().envelope(PATCH));

            EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                    () -> artifacts(releases.keys()).signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled));

            assertEquals(FailureClass.INTEGRITY, EmbeddedServerException.classOf(refused));
            assertTrue(refused.getMessage().contains("does not verify"), refused.getMessage());
            assertFalse(Files.exists(releases.files().envelope(PATCH)));
        } finally {
            stranger.close();
        }
    }

    @Test
    void anInstalledReleaseIsReadAfterItsKeyWasRevokedAndANewOneIsNot() throws Exception {
        releases.publish(PATCH);
        releases.mirror(mirror, PATCH);
        releases.revokeTheSigner();
        ReleaseArtifacts artifacts = artifacts(releases.keys());

        assertEquals(PATCH, artifacts.signedRelease(PATCH, true, ReleaseArtifactsTest::neverCancelled).version());
        assertEquals(0, mirror.totalRequests());

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts.signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled));
        assertTrue(refused.getMessage().contains("does not verify"), refused.getMessage());
    }

    @Test
    void aMissingReleaseFileOfAnInstalledVersionIsDownloadedOnlyWithAKeyThatIsStillTrusted() throws Exception {
        releases.publish(PATCH);
        releases.mirror(mirror, PATCH);
        Files.delete(releases.files().envelope(PATCH));
        releases.revokeTheSigner();

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts(releases.keys()).signedRelease(PATCH, true, ReleaseArtifactsTest::neverCancelled));

        assertEquals(FailureClass.INTEGRITY, EmbeddedServerException.classOf(refused));
        assertTrue(refused.getMessage().contains("does not verify"), refused.getMessage());
        assertFalse(Files.exists(releases.files().envelope(PATCH)));
    }

    @Test
    void aDamagedStateFileIsReportedAsItselfAndNotAsADiskProblem() throws Exception {
        releases.publish(PATCH);
        releases.mirror(mirror, PATCH);
        Files.write(releases.files().root().resolve(UpdateFiles.REVOKED_KEYS), new byte[] {'{'});
        ReleaseArtifacts artifacts = artifacts(releases.keys());

        UpdateStateException kept = assertThrows(UpdateStateException.class,
                () -> artifacts.signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled));
        Files.delete(releases.files().envelope(PATCH));
        UpdateStateException downloaded = assertThrows(UpdateStateException.class,
                () -> artifacts.signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled));

        assertTrue(kept.getMessage().contains(UpdateFiles.REVOKED_KEYS), kept.getMessage());
        assertTrue(downloaded.getMessage().contains(UpdateFiles.REVOKED_KEYS), downloaded.getMessage());
    }

    @Test
    void anArchiveThatContainsAnotherVersionIsRefusedAfterOneMoreDownload() throws Exception {
        Path zip = releases.publish(PATCH, NEXT_PATCH);
        releases.mirror(mirror, PATCH);
        ReleaseArtifacts artifacts = artifacts(releases.keys());
        SignedRelease release = artifacts.signedRelease(PATCH, false, ReleaseArtifactsTest::neverCancelled);

        EmbeddedServerException refused = assertThrows(EmbeddedServerException.class,
                () -> artifacts.release(release, ReleaseArtifactsTest::neverCancelled));

        assertEquals(FailureClass.INTEGRITY, EmbeddedServerException.classOf(refused));
        assertTrue(refused.getMessage().contains("contains modl 3.0.2"), refused.getMessage());
        assertEquals(1, mirror.requests(PATCH.toString(), EmbeddedReleases.archiveName(PATCH)));
        assertFalse(Files.exists(zip));
    }

    private ReleaseArtifacts artifacts(ReleaseKeys keys) {
        return releases.artifacts(keys, Collections.singletonMap(ForwardedSwitches.BASE_URL, mirror.baseUrl()));
    }

    private void publishPinned() {
        mirror.publish(PLUGIN.toString(), ARCHIVE, releases.baseArchive());
    }

    private void assertManualRemedy(EmbeddedServerException refused) {
        String message = refused.getMessage();
        assertTrue(message.contains("Download " + mirror.baseUrl() + "/download/v3.0.0/" + ARCHIVE + " by hand"), message);
        assertTrue(message.contains("the same build's dist folder"), message);
        assertTrue(message.contains("put it in " + paths.getServerDirectory()), message);
        assertTrue(message.contains(ConnectionYaml.EMBEDDED_DOWNLOAD_URL + " in " + EmbeddedReleases.CONFIG_PATH), message);
    }

    private static boolean neverCancelled() {
        return false;
    }
}
