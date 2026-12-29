package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.TestReleases;
import gg.modl.update.version.ReleaseVersion;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    void aHostOrLauncherFloorAboveTheVersionIsRefused() throws Exception {
        assertFloorRefused("requires a host newer than itself", "3.0.2", "3.0.1");
        assertFloorRefused("requires.launcher is newer than its version", "3.0.1", "3.0.2");

        ReleaseManifestTool.write(floorArguments("3.0.1", "3.0.1"));

        ReleaseManifest written = ReleaseManifest.parse(Files.readAllBytes(manifest));
        assertEquals(VERSION, written.minHostVersion());
        assertEquals(VERSION, written.minLauncherVersion());
    }

    private void assertFloorRefused(String expected, String host, String launcher) {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
            () -> ReleaseManifestTool.write(floorArguments(host, launcher)));
        assertTrue(failure.getMessage().contains(expected), failure.getMessage());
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

    @Test
    void theManifestCarriesTheRevokedKeys() throws Exception {
        String revoked = TestReleases.create().keyId();

        ReleaseManifestTool.write(manifestArguments("--revoke-keys", revoked));

        assertEquals(Set.of(revoked), ReleaseManifest.parse(Files.readAllBytes(manifest)).revokedKeys());
        ReleaseToolException failure = assertThrows(ReleaseToolException.class,
            () -> ReleaseManifestTool.write(manifestArguments("--revoke-keys", revoked + ",ABC")));
        assertTrue(failure.getMessage().contains("\"ABC\", which is not a key id"), failure.getMessage());
    }

    @Test
    void aRevocationThatOnlyTheSigningKeySignedIsRefused() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        String stolen = TestReleases.create().keyId();
        ReleaseManifestTool.write(manifestArguments("--revoke-keys", stolen));
        writeEnvelope(List.of(signing));

        ReleaseToolException failure = assertThrows(ReleaseToolException.class,
            () -> ReleaseEnvelopeCheck.check(checkArguments(signing, recovery)));

        assertTrue(failure.getMessage().contains("revokes " + stolen + ", but carries no recovery signature that may revoke it"), failure.getMessage());
    }

    @Test
    void aRevocationSignedByTheRecoveryKeyPasses() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        String stolen = TestReleases.create().keyId();
        ReleaseManifestTool.write(manifestArguments("--revoke-keys", stolen));
        writeEnvelope(List.of(signing, recovery));

        String report = ReleaseEnvelopeCheck.check(checkArguments(signing, recovery));

        assertTrue(report.contains(signing.keyId() + " (signing), " + recovery.keyId() + " (recovery), revokes " + stolen), report);
    }

    @Test
    void aReleaseSignedByAKeyItRevokesIsRefused() throws Exception {
        TestReleases oldSigning = TestReleases.create();
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        ReleaseManifestTool.write(manifestArguments("--revoke-keys", oldSigning.keyId()));
        writeEnvelope(List.of(oldSigning, signing, recovery));

        ReleaseToolException failure = assertThrows(ReleaseToolException.class,
            () -> ReleaseEnvelopeCheck.check(checkArguments(signing, recovery)));

        assertTrue(failure.getMessage().contains("signed by " + oldSigning.keyId() + ", which it revokes"), failure.getMessage());
    }

    @Test
    void aReleaseWithoutTheListedSigningKeyIsRefused() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        ReleaseManifestTool.write(manifestArguments());
        writeEnvelope(List.of(recovery));

        ReleaseToolException failure = assertThrows(ReleaseToolException.class,
            () -> ReleaseEnvelopeCheck.check(checkArguments(signing, recovery)));

        assertTrue(failure.getMessage().contains("not signed by the signing key"), failure.getMessage());
    }

    @Test
    void everySignatureByAListedKeyMustVerify() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        ReleaseManifestTool.write(manifestArguments());
        Map<String, Object> envelope = TestReleases.readJson(TestReleases.envelopeSignedBy(Files.readAllBytes(manifest),
            List.of(signing, recovery)));
        List<?> signatures = (List<?>) envelope.get("signatures");
        @SuppressWarnings("unchecked")
        Map<String, Object> stale = (Map<String, Object>) signatures.get(1);
        stale.put("signature", Base64.getEncoder().encodeToString(new byte[64]));
        Files.write(directory.resolve("modl-release.json"), TestReleases.writeJson(envelope));

        ReleaseToolException failure = assertThrows(ReleaseToolException.class,
            () -> ReleaseEnvelopeCheck.check(checkArguments(signing, recovery)));

        assertTrue(failure.getMessage().contains("signature by " + recovery.keyId() + " that does not verify"), failure.getMessage());
    }

    @Test
    void theEnvelopeToolWritesAnEnvelopeThatVerifies() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        ReleaseManifestTool.write(manifestArguments());
        Path signatures = writeSignatures(signatureLine(signing));

        String report = ReleaseEnvelopeTool.write(envelopeArguments(signatures, signing, recovery));

        assertTrue(report.endsWith("signed by " + signing.keyId()), report);
        assertTrue(ReleaseEnvelopeCheck.check(checkArguments(signing, recovery)).contains(signing.keyId() + " (signing)"));
        Map<String, Object> envelope = TestReleases.readJson(Files.readAllBytes(directory.resolve("modl-release.json")));
        assertEquals(signing.keyId(), envelope.get("keyId"));
    }

    @Test
    void theRecoverySignatureBecomesTheLegacyPairAndTheRevocationCounts() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        String stolen = TestReleases.create().keyId();
        ReleaseManifestTool.write(manifestArguments("--revoke-keys", stolen));
        Path signatures = writeSignatures(signatureLine(signing) + signatureLine(recovery));

        ReleaseEnvelopeTool.write(envelopeArguments(signatures, signing, recovery));

        Map<String, Object> envelope = TestReleases.readJson(Files.readAllBytes(directory.resolve("modl-release.json")));
        assertEquals(recovery.keyId(), envelope.get("keyId"));
        assertEquals(2, ((List<?>) envelope.get("signatures")).size());
        String report = ReleaseEnvelopeCheck.check(checkArguments(signing, recovery));
        assertTrue(report.contains(recovery.keyId() + " (recovery), revokes " + stolen), report);
    }

    @Test
    void theEnvelopeToolRefusesSignaturesItCannotPlace() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        TestReleases stranger = TestReleases.create();
        ReleaseManifestTool.write(manifestArguments());

        assertRefused("which is not a release key", writeSignatures(signatureLine(stranger)), signing, recovery);
        assertRefused("repeats the signature of " + signing.keyId(),
            writeSignatures(signatureLine(signing) + signatureLine(signing)), signing, recovery);
        assertRefused("is not \"<key id> <base64 signature>\"", writeSignatures(signing.keyId() + "\n"), signing, recovery);
        assertRefused("does not end in a base64 signature", writeSignatures(signing.keyId() + " not*base64\n"), signing, recovery);
        assertRefused("does not end in a base64 signature", writeSignatures(signing.keyId() + " \n"), signing, recovery);
        assertRefused("holds no signature", writeSignatures(""), signing, recovery);
    }

    private void assertRefused(String expected, Path signatures, TestReleases signing, TestReleases recovery) {
        ReleaseToolException failure = assertThrows(ReleaseToolException.class,
            () -> ReleaseEnvelopeTool.write(envelopeArguments(signatures, signing, recovery)));
        assertTrue(failure.getMessage().contains(expected), failure.getMessage());
    }

    private String signatureLine(TestReleases signer) throws IOException {
        return signer.keyId() + " " + Base64.getEncoder().encodeToString(signer.sign(Files.readAllBytes(manifest))) + "\n";
    }

    private Path writeSignatures(String text) throws IOException {
        Path signatures = directory.resolve("signatures-" + System.nanoTime() + ".txt");
        Files.write(signatures, text.getBytes(StandardCharsets.UTF_8));
        return signatures;
    }

    private String[] envelopeArguments(Path signatures, TestReleases signing, TestReleases recovery) throws IOException {
        Path keys = writeKeys(signing.keyLine(ReleaseKeyRole.SIGNING) + "\n" + recovery.keyLine(ReleaseKeyRole.RECOVERY) + "\n");
        return new String[] {"--payload", manifest.toString(), "--signatures", signatures.toString(),
            "--keys", keys.toString(), "--output", directory.resolve("modl-release.json").toString()};
    }

    @Test
    void theKeysCheckReportsEachKeyWithItsRole() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        Path keys = writeKeys(signing.keyLine(ReleaseKeyRole.SIGNING) + "\n" + recovery.keyLine(ReleaseKeyRole.RECOVERY) + "\n");
        Path report = directory.resolve("report/keys.txt");

        String printed = ReleaseKeysCheck.check(new String[] {"--keys", keys.toString(), "--report", report.toString()});

        assertTrue(printed.endsWith("lists " + signing.keyId() + " signing, " + recovery.keyId() + " recovery"), printed);
        assertEquals(printed + "\n", Files.readString(report));
    }

    @Test
    void theKeysCheckRefusesAnIncompleteOrForeignKeyFile() throws Exception {
        Path report = directory.resolve("report.txt");
        Path signingOnly = writeKeys(TestReleases.create().keyLine(ReleaseKeyRole.SIGNING) + "\n");
        ReleaseToolException incomplete = assertThrows(ReleaseToolException.class,
            () -> ReleaseKeysCheck.check(new String[] {"--keys", signingOnly.toString(), "--report", report.toString()}));
        assertTrue(incomplete.getMessage().contains("no recovery key"), incomplete.getMessage());

        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        byte[] rsaKey = rsa.generateKeyPair().getPublic().getEncoded();
        Path foreign = writeKeys("recovery " + Base64.getEncoder().encodeToString(rsaKey) + "\n");
        ReleaseToolException notEd25519 = assertThrows(ReleaseToolException.class,
            () -> ReleaseKeysCheck.check(new String[] {"--keys", foreign.toString(), "--report", report.toString()}));
        assertTrue(notEd25519.getMessage().contains("is not an Ed25519 public key"), notEd25519.getMessage());
    }

    private Path writeKeys(String text) throws IOException {
        Path keys = directory.resolve("keys-" + System.nanoTime() + ".txt");
        Files.write(keys, text.getBytes(StandardCharsets.UTF_8));
        return keys;
    }

    private void writeEnvelope(List<TestReleases> signers) throws IOException {
        Files.write(directory.resolve("modl-release.json"), TestReleases.envelopeSignedBy(Files.readAllBytes(manifest), signers));
    }

    private String[] checkArguments(TestReleases signing, TestReleases recovery) throws IOException {
        Files.write(directory.resolve("trusted.txt"), (signing.keyLine(ReleaseKeyRole.SIGNING) + "\n"
            + recovery.keyLine(ReleaseKeyRole.RECOVERY) + "\n").getBytes(StandardCharsets.UTF_8));
        return new String[] {"--version", VERSION.toString(),
            "--envelope", directory.resolve("modl-release.json").toString(),
            "--keys", directory.resolve("trusted.txt").toString(),
            "--payload", manifest.toString(),
            "--artifacts", artifacts.toString()};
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
        Files.write(directory.resolve("trusted.txt"), (keys.keyLine(ReleaseKeyRole.SIGNING) + "\n"
            + TestReleases.create().keyLine(ReleaseKeyRole.RECOVERY) + "\n").getBytes(StandardCharsets.UTF_8));
        List<String> arguments = new ArrayList<>(List.of("--version", VERSION.toString(),
            "--envelope", directory.resolve("modl-release.json").toString(),
            "--keys", directory.resolve("trusted.txt").toString(),
            "--payload", manifest.toString(),
            "--artifacts", artifacts.toString()));
        arguments.addAll(List.of(extra));
        return arguments.toArray(new String[0]);
    }

    private String[] floorArguments(String host, String launcher) {
        List<String> arguments = new ArrayList<>(List.of(manifestArguments("--requires-launcher", launcher)));
        arguments.set(arguments.indexOf("--requires-host") + 1, host);
        return arguments.toArray(new String[0]);
    }

    private String[] manifestArguments(String... extra) {
        List<String> arguments = new ArrayList<>(List.of(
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
            "--output", manifest.toString()));
        arguments.addAll(List.of(extra));
        return arguments.toArray(new String[0]);
    }
}
