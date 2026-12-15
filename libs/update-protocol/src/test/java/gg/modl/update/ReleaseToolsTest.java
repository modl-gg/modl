package gg.modl.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReleaseToolsTest {
    private static final ReleaseVersion VERSION = ReleaseVersion.parse("3.0.1");
    private static final String DIGEST = "sha256:" + "d".repeat(64);

    @TempDir
    Path directory;
    private Path artifacts;
    private Path manifest;

    @BeforeEach
    void writeArtifacts() throws IOException {
        artifacts = Files.createDirectories(directory.resolve("dist"));
        manifest = directory.resolve("release/manifest.json");
        for (ArtifactKind kind : ArtifactKind.values()) {
            Files.write(artifacts.resolve(kind.fileName(VERSION)), kind.manifestKey().getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void theManifestListsEveryArtifactWithItsHashAndSize() throws Exception {
        ReleaseManifestTool.write(manifestArguments());

        ReleaseManifest written = ReleaseManifest.parse(Files.readAllBytes(manifest));
        assertEquals(VERSION, written.version());
        assertEquals(ReleaseVersion.parse("3.0.0-rc.1"), written.minUpgradeFrom());
        assertEquals(ReleaseVersion.parse("3.0.0"), written.minHostVersion());
        assertEquals(21, written.minJava());
        assertTrue(written.critical());
        assertEquals(DIGEST, written.imageDigest());
        assertEquals(Instant.parse("2026-12-01T12:00:00Z"), written.publishedAt());
        for (ArtifactKind kind : ArtifactKind.values()) {
            ReleaseArtifact artifact = written.artifact(kind).orElseThrow();
            Path file = artifacts.resolve(kind.fileName(VERSION));
            assertEquals(ArtifactFiles.sha256(file), artifact.sha256());
            assertEquals(Files.size(file), artifact.size());
        }
    }

    @Test
    void writingTheSameInputsTwiceGivesTheSameBytes() throws Exception {
        ReleaseManifestTool.write(manifestArguments());
        byte[] first = Files.readAllBytes(manifest);
        ReleaseManifestTool.write(manifestArguments());

        assertArrayEquals(first, Files.readAllBytes(manifest));
    }

    @Test
    void aMissingArtifactNamesTheFile() throws IOException {
        Files.delete(artifacts.resolve(ArtifactKind.EMBEDDED.fileName(VERSION)));

        ReleaseToolException failure = assertThrows(ReleaseToolException.class, () -> ReleaseManifestTool.write(manifestArguments()));

        assertTrue(failure.getMessage().contains("modl-embedded-3.0.1.zip"), failure.getMessage());
    }

    @Test
    void anUnknownOrMissingArgumentIsRefused() {
        assertThrows(ReleaseToolException.class, () -> ReleaseManifestTool.write(new String[] {"--channel", "stable"}));
        assertThrows(ReleaseToolException.class, () -> ReleaseManifestTool.write(new String[] {"--version", "3.0.1"}));
    }

    @Test
    void anOpensslStyleEnvelopeOfTheManifestVerifies() throws Exception {
        TestReleases signer = signedRelease();

        String report = ReleaseEnvelopeCheck.check(checkArguments(signer, "--image-digest", DIGEST));

        assertTrue(report.contains(signer.keyId()), report);
    }

    @Test
    void anotherKeyIsRefused() throws Exception {
        signedRelease();
        TestReleases stranger = TestReleases.create();

        assertThrows(ReleaseVerificationException.class, () -> ReleaseEnvelopeCheck.check(checkArguments(stranger)));
    }

    @Test
    void anArtifactChangedAfterSigningIsRefused() throws Exception {
        TestReleases signer = signedRelease();
        Files.write(artifacts.resolve(ArtifactKind.PLUGIN.fileName(VERSION)), new byte[] {1, 2, 3});

        assertThrows(ArtifactMismatchException.class, () -> ReleaseEnvelopeCheck.check(checkArguments(signer)));
    }

    @Test
    void aPayloadOtherThanTheReviewedManifestIsRefused() throws Exception {
        TestReleases signer = signedRelease();
        Files.write(manifest, "{}".getBytes(StandardCharsets.UTF_8));

        assertThrows(ReleaseToolException.class, () -> ReleaseEnvelopeCheck.check(checkArguments(signer)));
    }

    @Test
    void imageJarsMustBeTheSignedServerJar() throws Exception {
        TestReleases signer = signedRelease();
        Path image = Files.createDirectories(directory.resolve("image"));
        Files.copy(artifacts.resolve(ArtifactKind.SERVER.fileName(VERSION)), image.resolve("linux-amd64.jar"));

        assertTrue(ReleaseEnvelopeCheck.check(checkArguments(signer, "--image-jars", image.toString())).contains("linux-amd64.jar"));

        Files.write(image.resolve("linux-arm64.jar"), new byte[] {1});
        assertThrows(ReleaseToolException.class, () -> ReleaseEnvelopeCheck.check(checkArguments(signer, "--image-jars", image.toString())));
    }

    @Test
    void anotherImageDigestIsRefused() throws Exception {
        TestReleases signer = signedRelease();

        assertThrows(ReleaseToolException.class,
            () -> ReleaseEnvelopeCheck.check(checkArguments(signer, "--image-digest", "sha256:" + "e".repeat(64))));
    }

    @Test
    void aFailingToolExitsWithItsMessage() {
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        int status = ReleaseTools.run(ReleaseManifestTool::write, new String[0], new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(errors, true, StandardCharsets.UTF_8));

        assertEquals(1, status);
        assertTrue(errors.toString(StandardCharsets.UTF_8).contains("--version is required"));
    }

    private TestReleases signedRelease() throws Exception {
        ReleaseManifestTool.write(manifestArguments());
        TestReleases signer = TestReleases.create();
        byte[] payload = Files.readAllBytes(manifest);
        Files.write(directory.resolve("modl-release.json"),
            TestReleases.legacyEnvelope(payload, signer.sign(payload), signer.keyId(), SignedRelease.ENVELOPE_FORMAT));
        return signer;
    }

    private String[] checkArguments(TestReleases keys, String... extra) throws IOException {
        Files.write(directory.resolve("trusted.txt"), (keys.publicKeyLine() + "\n").getBytes(StandardCharsets.UTF_8));
        List<String> arguments = new ArrayList<>(List.of("--version", VERSION.toString(),
            "--envelope", directory.resolve("modl-release.json").toString(),
            "--keys", directory.resolve("trusted.txt").toString(),
            "--payload", manifest.toString(),
            "--artifacts", artifacts.toString()));
        arguments.addAll(List.of(extra));
        return arguments.toArray(new String[0]);
    }

    private String[] manifestArguments() {
        return new String[] {
            "--version", VERSION.toString(),
            "--artifacts", artifacts.toString(),
            "--min-java", "21",
            "--commit", TestReleases.COMMIT,
            "--published-at", "2026-12-01T12:00:00Z",
            "--image-repository", TestReleases.IMAGE_REPOSITORY,
            "--image-digest", DIGEST,
            "--critical", "true",
            "--min-upgrade-from", "3.0.0-rc.1",
            "--requires-host", "3.0.0",
            "--output", manifest.toString(),
        };
    }
}
