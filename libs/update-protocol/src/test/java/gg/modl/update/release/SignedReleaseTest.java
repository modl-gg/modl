package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.TestReleases;
import gg.modl.update.host.BuildContract;
import gg.modl.update.release.ReleaseVerificationException.Reason;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class SignedReleaseTest {
    @Test
    void verifiesAnEnvelopeSignedByOpenssl() throws Exception {
        ReleaseKeys keys = ReleaseKeys.parse(resource("openssl-release-keys.txt"));
        byte[] envelope = resource("openssl-release.json").getBytes(StandardCharsets.UTF_8);

        SignedRelease release = SignedRelease.verify(envelope, keys);

        assertEquals(ReleaseVersion.parse("3.0.1"), release.version());
        ReleaseArtifact server = release.manifest().artifact(ArtifactKind.SERVER).orElseThrow();
        assertEquals("modl-server-3.0.1.jar", server.file());
        assertEquals(3000, server.size());
        assertEquals(ReleaseVersion.parse("3.0.0"), release.manifest().minUpgradeFrom());
        assertArrayEquals(envelope, release.envelope());
    }

    @Test
    void anOlderReleaseWithoutTheFabricModStillVerifies() throws Exception {
        ReleaseKeys keys = ReleaseKeys.parse(resource("openssl-release-keys.txt"));

        SignedRelease release = SignedRelease.verify(resource("openssl-release.json").getBytes(StandardCharsets.UTF_8), keys);

        assertTrue(release.manifest().artifact(ArtifactKind.PLUGIN).isPresent());
        assertFalse(release.manifest().artifact(ArtifactKind.FABRIC).isPresent());
    }

    @Test
    void aReleaseListsItsFabricMod() throws Exception {
        TestReleases releases = TestReleases.create();

        SignedRelease release = SignedRelease.verify(releases.envelope(TestReleases.manifest("3.0.1")), releases.keys());

        assertEquals("modl-fabric-3.0.1.jar", release.manifest().artifact(ArtifactKind.FABRIC).orElseThrow().file());
    }

    @Test
    void rejectsATamperedPayload() {
        TestReleases releases = TestReleases.create();
        byte[] payload = TestReleases.manifest("3.0.1").write();
        byte[] signature = releases.sign(payload);
        byte[] tampered = Arrays.copyOf(payload, payload.length);
        tampered[tampered.length - 3] ^= 1;

        assertReason(Reason.INVALID_SIGNATURE, TestReleases.legacyEnvelope(tampered, signature, releases.keyId(), 1), releases.keys());
    }

    @Test
    void rejectsAnUnknownKey() {
        TestReleases signer = TestReleases.create();

        assertReason(Reason.INVALID_SIGNATURE, signer.envelope(TestReleases.manifest("3.0.1")), TestReleases.create().keys());
    }

    @Test
    void acceptsAnyTrustedSignatureAmongSeveral() throws Exception {
        TestReleases retired = TestReleases.create();
        TestReleases current = TestReleases.create();
        byte[] envelope = TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1").write(), List.of(retired, current));

        SignedRelease release = SignedRelease.verify(envelope, current.keys());

        assertEquals(Set.of(current.keyId()), release.verifiedKeyIds());
        assertEquals(Set.of(retired.keyId(), current.keyId()), release.signerKeyIds());
        assertTrue(release.signedByAnyOf(Set.of(retired.keyId())));
    }

    @Test
    void aBrokenTrustedSignatureDoesNotHideAValidOne() throws Exception {
        TestReleases broken = TestReleases.create();
        TestReleases valid = TestReleases.create();
        Map<String, Object> envelope = TestReleases.readJson(
            TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1").write(), List.of(broken, valid)));
        String wrong = Base64.getEncoder().encodeToString(new byte[64]);
        envelope.put("signature", wrong);
        List<?> signatures = (List<?>) envelope.get("signatures");
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) signatures.get(0);
        first.put("signature", wrong);
        ReleaseKeys both = TestReleases.keys(broken, valid);

        assertEquals(Set.of(valid.keyId()), SignedRelease.verify(TestReleases.writeJson(envelope), both).verifiedKeyIds());
        assertReason(Reason.INVALID_SIGNATURE, TestReleases.writeJson(envelope), broken.keys());
    }

    @Test
    void aBrokenSignatureOfAKeyTheVerifierKnowsNeverCountsForTheHost() throws Exception {
        TestReleases hostKey = TestReleases.create();
        TestReleases backendKey = TestReleases.create();
        Map<String, Object> envelope = TestReleases.readJson(
            TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1").write(), List.of(hostKey, backendKey)));
        String wrong = Base64.getEncoder().encodeToString(new byte[64]);
        envelope.put("signature", wrong);
        List<?> signatures = (List<?>) envelope.get("signatures");
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) signatures.get(0);
        first.put("signature", wrong);

        SignedRelease release = SignedRelease.verify(TestReleases.writeJson(envelope), TestReleases.keys(hostKey, backendKey));

        assertEquals(Set.of(hostKey.keyId(), backendKey.keyId()), release.signerKeyIds());
        assertFalse(release.signedByAnyOf(Set.of(hostKey.keyId())));
        assertTrue(release.signedByAnyOf(Set.of(backendKey.keyId())));
    }

    @Test
    void anUnknownSignerCountsForTheHostOnlyWithAnAlgorithmTheHostVerifies() throws Exception {
        TestReleases backendKey = TestReleases.create();
        TestReleases hostKey = TestReleases.create();
        TestReleases otherKey = TestReleases.create();
        Map<String, Object> envelope = TestReleases.readJson(
            TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1").write(), List.of(backendKey, hostKey, otherKey)));
        List<?> signatures = (List<?>) envelope.get("signatures");
        @SuppressWarnings("unchecked")
        Map<String, Object> other = (Map<String, Object>) signatures.get(2);
        other.put("algorithm", "rsa");

        SignedRelease release = SignedRelease.verify(TestReleases.writeJson(envelope), backendKey.keys());

        assertTrue(release.signedByAnyOf(Set.of(hostKey.keyId())));
        assertFalse(release.signedByAnyOf(Set.of(otherKey.keyId())));
    }

    @Test
    void aKeyTheReleaseRevokesNeverCountsForTheHost() throws Exception {
        TestReleases retired = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        byte[] payload = TestReleases.manifest("3.0.1").revokeKey(retired.keyId()).write();
        byte[] envelope = TestReleases.envelopeSignedBy(payload, List.of(retired, recovery));

        SignedRelease known = SignedRelease.verify(envelope, TestReleases.keys(retired, recovery));
        SignedRelease unknown = SignedRelease.verify(envelope, recovery.keys());

        assertEquals(Set.of(retired.keyId()), known.honoredRevocations().keys());
        assertFalse(known.signedByAnyOf(Set.of(retired.keyId())));
        assertFalse(unknown.signedByAnyOf(Set.of(retired.keyId())));
        assertTrue(unknown.signedByAnyOf(Set.of(recovery.keyId())));
    }

    @Test
    void refusesAReleaseThatRevokesItsOwnKey() {
        TestReleases signer = TestReleases.create();

        assertReason(Reason.INVALID_MANIFEST, signer.envelope(TestReleases.manifest("3.0.1").revokeKey(signer.keyId())), signer.keys());
    }

    @Test
    void readsRevocationsOfOtherKeys() throws Exception {
        TestReleases signer = TestReleases.create();
        String retired = TestReleases.create().keyId();

        SignedRelease release = SignedRelease.verify(signer.envelope(TestReleases.manifest("3.0.1").revokeKey(retired)), signer.keys());

        assertEquals(Set.of(retired), release.manifest().revokedKeys());
        assertEquals(Set.of(retired), release.honoredRevocations().keys());
        assertEquals(Set.of(signer.keyId()), release.honoredRevocations().revokers(retired));
    }

    @Test
    void namesAReleaseKeyThatIsNotEd25519() throws Exception {
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        byte[] rsaKey = rsa.generateKeyPair().getPublic().getEncoded();
        ReleaseKeys keys = ReleaseKeys.parse(ReleaseKeyRole.RECOVERY.token() + " " + Base64.getEncoder().encodeToString(rsaKey));
        byte[] payload = TestReleases.manifest("3.0.1").write();
        byte[] envelope = TestReleases.legacyEnvelope(payload, TestReleases.create().sign(payload), ReleaseKeys.keyId(rsaKey), 1);

        ReleaseVerificationException failure = assertThrows(ReleaseVerificationException.class,
            () -> SignedRelease.verify(envelope, keys));

        assertEquals(Reason.INVALID_SIGNATURE, failure.reason());
        assertEquals("The release key is not an Ed25519 public key", failure.getMessage());
    }

    @Test
    void reportsNewerFormatsAsUnsupported() {
        TestReleases releases = TestReleases.create();
        byte[] payload = TestReleases.manifest("3.0.1").write();
        assertReason(Reason.UNSUPPORTED_FORMAT, TestReleases.legacyEnvelope(payload, releases.sign(payload), releases.keyId(), 2),
            releases.keys());

        assertReason(Reason.UNSUPPORTED_FORMAT, releases.envelope(changed(manifest -> manifest.put("format", 2))), releases.keys());
    }

    @Test
    void rejectsOversizeEnvelopes() {
        byte[] oversize = new byte[SignedRelease.MAX_ENVELOPE_BYTES + 1];
        Arrays.fill(oversize, (byte) ' ');

        assertReason(Reason.INVALID_MANIFEST, oversize, TestReleases.create().keys());
    }

    @Test
    void rejectsDuplicateKeys() {
        TestReleases releases = TestReleases.create();
        byte[] payload = "{\"format\":1,\"product\":\"modl\",\"product\":\"other\"}".getBytes(StandardCharsets.UTF_8);

        assertReason(Reason.INVALID_MANIFEST, releases.envelope(payload), releases.keys());
    }

    @Test
    void rejectsSignedButInvalidManifests() {
        TestReleases releases = TestReleases.create();
        assertReason(Reason.INVALID_MANIFEST, releases.envelope(changed(manifest -> manifest.put("channel", "stable"), "3.0.1-rc.1")),
            releases.keys());
        assertReason(Reason.INVALID_MANIFEST, releases.envelope(changed(manifest -> manifest.put("product", "other"))), releases.keys());
        assertReason(Reason.INVALID_MANIFEST, releases.envelope(changed(manifest ->
            artifact(manifest, "server").put("file", "../modl-server-3.0.1.jar"))), releases.keys());
        assertReason(Reason.INVALID_MANIFEST, releases.envelope(changed(manifest ->
            artifact(manifest, "server").put("file", "modl-server-latest.jar"))), releases.keys());
        assertReason(Reason.INVALID_MANIFEST, releases.envelope(changed(manifest -> manifest.remove("minJava"))), releases.keys());
    }

    @Test
    void readsAFutureManifestWithFieldsAndArtifactsItDoesNotKnow() throws Exception {
        TestReleases releases = TestReleases.create();
        byte[] payload = changed(manifest -> {
            manifest.put("notes", "added later");
            manifest.remove("commit");
            manifest.remove("image");
            manifest.remove("launcherApi");
            manifest.remove("embeddedHostApi");
            Map<String, Object> fabric = new LinkedHashMap<>();
            fabric.put("file", "modl-fabric-1.21.11-3.0.2.jar");
            fabric.put("sha256", TestReleases.PLACEHOLDER_SHA256);
            fabric.put("size", 10);
            artifacts(manifest).put("fabric-1.21.11", fabric);
            artifacts(manifest).remove("plugin");
        }, "3.0.2");

        ReleaseManifest manifest = SignedRelease.verify(releases.envelope(payload), releases.keys()).manifest();

        assertEquals(ReleaseVersion.parse("3.0.2"), manifest.version());
        assertFalse(manifest.artifact(ArtifactKind.PLUGIN).isPresent());
        assertTrue(manifest.artifact(ArtifactKind.SERVER).isPresent());
        assertNull(manifest.imageDigest());
        assertTrue(manifest.unknownRequirements().isEmpty());
    }

    @Test
    void collectsRequirementsItDoesNotKnow() throws Exception {
        TestReleases releases = TestReleases.create();
        byte[] payload = changed(manifest -> {
            Map<String, Object> requires = new LinkedHashMap<>();
            requires.put("host", "3.0.1");
            requires.put("glibc", "2.40");
            manifest.put("requires", requires);
        });

        ReleaseManifest manifest = SignedRelease.verify(releases.envelope(payload), releases.keys()).manifest();

        assertEquals(ReleaseVersion.parse("3.0.1"), manifest.minHostVersion());
        assertEquals(Set.of("glibc"), manifest.unknownRequirements());
    }

    @Test
    void theWriterRoundTripsThroughTheReader() throws Exception {
        TestReleases releases = TestReleases.create();
        ReleaseManifest manifest = SignedRelease.verify(releases.envelope(TestReleases.manifest("3.0.4")
            .critical(true)
            .minLauncherVersion(ReleaseVersion.parse("3.0.3"))), releases.keys()).manifest();

        assertTrue(manifest.critical());
        assertEquals(ReleaseVersion.parse("3.0.3"), manifest.minLauncherVersion());
        assertNull(manifest.minHostVersion());
        assertEquals(BuildContract.MIN_JAVA, manifest.minJava());
        assertEquals("sha256:" + TestReleases.PLACEHOLDER_SHA256, manifest.imageDigest());
    }

    @Test
    void theWriterRefusesAnIncompleteRelease() {
        assertThrows(IllegalStateException.class, () -> ReleaseManifestWriter.forVersion(ReleaseVersion.parse("3.0.1")).write());
    }

    private static byte[] changed(Consumer<Map<String, Object>> change) {
        return changed(change, "3.0.1");
    }

    private static byte[] changed(Consumer<Map<String, Object>> change, String version) {
        Map<String, Object> manifest = new LinkedHashMap<>(TestReleases.readJson(TestReleases.manifest(version).write()));
        Map<String, Object> artifacts = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : artifacts(manifest).entrySet()) {
            artifacts.put(entry.getKey(), new LinkedHashMap<>(castMap(entry.getValue())));
        }
        manifest.put("artifacts", artifacts);
        change.accept(manifest);
        return TestReleases.writeJson(manifest);
    }

    private static Map<String, Object> artifacts(Map<String, Object> manifest) {
        return castMap(manifest.get("artifacts"));
    }

    private static Map<String, Object> artifact(Map<String, Object> manifest, String kind) {
        return castMap(artifacts(manifest).get(kind));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static void assertReason(Reason expected, byte[] envelope, ReleaseKeys keys) {
        ReleaseVerificationException failure = assertThrows(ReleaseVerificationException.class,
            () -> SignedRelease.verify(envelope, keys));
        assertEquals(expected, failure.reason(), failure.getMessage());
    }

    private static String resource(String name) throws IOException {
        try (InputStream input = SignedReleaseTest.class.getResourceAsStream(name)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
