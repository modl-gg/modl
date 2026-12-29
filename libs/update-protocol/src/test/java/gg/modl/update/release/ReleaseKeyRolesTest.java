package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.TestReleases;
import gg.modl.update.release.ReleaseVerificationException.Reason;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.UpdateFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReleaseKeyRolesTest {
    @TempDir
    Path dataDirectory;

    private final TestReleases signing = TestReleases.create();
    private final TestReleases recovery = TestReleases.create();
    private final TestReleases spareRecovery = TestReleases.create();
    private UpdateFiles files;
    private ReleaseTrust trust;

    @BeforeEach
    void trustTheThreeKeys() {
        files = new UpdateFiles(dataDirectory);
        trust = ReleaseTrust.of(ReleaseKeys.parse(signing.keyLine(ReleaseKeyRole.SIGNING) + "\n"
            + recovery.keyLine(ReleaseKeyRole.RECOVERY) + "\n" + spareRecovery.keyLine(ReleaseKeyRole.RECOVERY)), files);
    }

    @Test
    void aSigningKeyCannotRevokeARecoveryKey() throws Exception {
        SignedRelease release = trust.verify(signing.envelope(TestReleases.manifest("3.0.1").revokeKey(recovery.keyId())));

        assertEquals(Set.of(recovery.keyId()), release.manifest().revokedKeys());
        assertTrue(release.honoredRevocations().isEmpty());
        assertTrue(files.readRevokedKeys().isEmpty());
        assertEquals(Set.of(signing.keyId(), recovery.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
        assertEquals("3.0.2", trust.verify(recovery.envelope(TestReleases.manifest("3.0.2").revokeKey(signing.keyId())))
            .version().toString());
    }

    @Test
    void aSigningKeyCannotRevokeAnyKey() throws Exception {
        String retired = TestReleases.create().keyId();

        assertTrue(trust.verify(signing.envelope(TestReleases.manifest("3.0.1").revokeKey(retired))).honoredRevocations().isEmpty());
        assertTrue(files.readRevokedKeys().isEmpty());
    }

    @Test
    void aRecoveryKeyRevokesTheSigningKeyForGood() throws Exception {
        SignedRelease release = trust.verify(recovery.envelope(TestReleases.manifest("3.0.1").revokeKey(signing.keyId())));

        assertEquals(Set.of(signing.keyId()), release.honoredRevocations().keys());
        assertEquals(Set.of(signing.keyId()), files.readRevokedKeys().keys());
        assertEquals(Set.of(recovery.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
        assertReason(Reason.INVALID_SIGNATURE, signing.envelope(TestReleases.manifest("3.0.2")));
        assertReason(Reason.INVALID_SIGNATURE, signing.envelope(TestReleases.manifest("3.0.2").revokeKey(recovery.keyId())));
        assertEquals(Set.of(recovery.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
    }

    @Test
    void anInstalledReleaseStaysTrustedAfterItsKeyIsRevoked() throws Exception {
        byte[] installed = signing.envelope(TestReleases.manifest("3.0.1"));
        trust.verify(recovery.envelope(TestReleases.manifest("3.0.2").revokeKey(signing.keyId())));

        assertReason(Reason.INVALID_SIGNATURE, installed);
        assertEquals("3.0.1", trust.verifyInstalled(installed).version().toString());
        assertEquals(Set.of(signing.keyId(), recovery.keyId(), spareRecovery.keyId()), trust.installedKeyIds());
        assertThrows(ReleaseVerificationException.class,
            () -> trust.verifyInstalled(TestReleases.create().envelope(TestReleases.manifest("3.0.1"))));
    }

    @Test
    void checkingAnInstalledReleaseRecordsNoRevocation() throws Exception {
        trust.verifyInstalled(recovery.envelope(TestReleases.manifest("3.0.1").revokeKey(signing.keyId())));

        assertTrue(files.readRevokedKeys().isEmpty());
    }

    @Test
    void onlyAnotherRecoveryKeyRevokesARecoveryKey() throws Exception {
        SignedRelease release = trust.verify(spareRecovery.envelope(TestReleases.manifest("3.0.1").revokeKey(recovery.keyId())));

        assertEquals(Set.of(recovery.keyId()), release.honoredRevocations().keys());
        assertEquals(Set.of(signing.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
        assertReason(Reason.INVALID_SIGNATURE, recovery.envelope(TestReleases.manifest("3.0.2").revokeKey(spareRecovery.keyId())));
        assertEquals(Set.of(recovery.keyId()), files.readRevokedKeys().keys());
    }

    @Test
    void aReleaseNeverRevokesAKeyThatSignedItWithoutARecoverySignature() {
        assertReason(Reason.INVALID_MANIFEST, recovery.envelope(TestReleases.manifest("3.0.1").revokeKey(recovery.keyId())));
        assertReason(Reason.INVALID_MANIFEST, signing.envelope(TestReleases.manifest("3.0.1").revokeKey(signing.keyId())));
        assertReason(Reason.INVALID_MANIFEST, TestReleases.envelopeSignedBy(
            TestReleases.manifest("3.0.1").revokeKey(recovery.keyId()).write(), List.of(signing, recovery)));
    }

    @Test
    void theRevokedSigningKeyCannotBlockTheRecoveryReleaseBySigningItToo() throws Exception {
        SignedRelease release = trust.verify(TestReleases.envelopeSignedBy(
            TestReleases.manifest("3.0.1").revokeKey(signing.keyId()).write(), List.of(signing, recovery)));

        assertEquals(Set.of(recovery.keyId()), release.verifiedKeyIds());
        assertEquals(Set.of(signing.keyId()), files.readRevokedKeys().keys());
    }

    @Test
    void aReleaseThatRevokesEveryKeyThatSignedItIsRefused() {
        assertReason(Reason.INVALID_MANIFEST, TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1")
            .revokeKey(recovery.keyId()).revokeKey(spareRecovery.keyId()).write(), List.of(recovery, spareRecovery)));
    }

    @Test
    void aReleaseSignedByBothRolesRevokesWithTheRecoverySignature() throws Exception {
        SignedRelease release = trust.verify(TestReleases.envelopeSignedBy(
            TestReleases.manifest("3.0.1").revokeKey(spareRecovery.keyId()).write(), List.of(signing, recovery)));

        assertEquals(Set.of(signing.keyId(), recovery.keyId()), release.verifiedKeyIds());
        assertEquals(Set.of(spareRecovery.keyId()), release.honoredRevocations().keys());
        assertEquals(Set.of(spareRecovery.keyId()), files.readRevokedKeys().keys());
    }

    @Test
    void aBrokenRecoverySignatureBesideAValidSigningSignatureRevokesNothing() throws Exception {
        Map<String, Object> envelope = TestReleases.readJson(TestReleases.envelopeSignedBy(
            TestReleases.manifest("3.0.1").revokeKey(spareRecovery.keyId()).write(), List.of(signing, recovery)));
        List<?> signatures = (List<?>) envelope.get("signatures");
        @SuppressWarnings("unchecked")
        Map<String, Object> recoverySignature = (Map<String, Object>) signatures.get(1);
        recoverySignature.put("signature", Base64.getEncoder().encodeToString(new byte[64]));

        SignedRelease release = trust.verify(TestReleases.writeJson(envelope));

        assertEquals(Set.of(signing.keyId()), release.verifiedKeyIds());
        assertTrue(release.honoredRevocations().isEmpty());
        assertTrue(files.readRevokedKeys().isEmpty());
    }

    @Test
    void aRecoveryKeyThisInstallDoesNotKnowRevokesNothing() throws Exception {
        TestReleases unknownRecovery = TestReleases.create();
        byte[] envelope = TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1").revokeKey(recovery.keyId()).write(),
            List.of(signing, unknownRecovery));

        assertTrue(trust.verify(envelope).honoredRevocations().isEmpty());
        assertTrue(files.readRevokedKeys().isEmpty());
    }

    @Test
    void aRevocationIsRecordedWithTheRecoveryKeyThatMadeItCount() throws Exception {
        trust.verify(recovery.envelope(TestReleases.manifest("3.0.1").revokeKey(signing.keyId())));

        assertEquals(Set.of(recovery.keyId()), files.readRevokedKeys().revokers(signing.keyId()));
        String written = new String(Files.readAllBytes(revokedKeysFile()), StandardCharsets.UTF_8);
        assertTrue(written.contains("\"revocations\""), written);
    }

    @Test
    void aBareRecordOfTheRecoveryKeyFromAnOlderReaderIsIgnored() throws Exception {
        writeRevokedKeys("{\"format\":1,\"keys\":[\"" + recovery.keyId() + "\"]}");

        assertEquals(Set.of(signing.keyId(), recovery.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
        assertEquals(Set.of(signing.keyId()), trust.verify(recovery.envelope(TestReleases.manifest("3.0.1").revokeKey(signing.keyId())))
            .honoredRevocations().keys());
        assertEquals(Set.of(recovery.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
    }

    @Test
    void aBareRecordOfTheSigningKeyFromAnOlderReaderStillCounts() throws Exception {
        writeRevokedKeys("{\"format\":1,\"keys\":[\"" + signing.keyId() + "\"]}");

        assertEquals(Set.of(recovery.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
    }

    @Test
    void aRecordedRecoveryRevocationCountsOnlyWhenAnotherRecoveryKeyMadeIt() throws Exception {
        writeRevokedKeys(revocation(recovery.keyId(), signing.keyId()));
        assertTrue(trust.keys().knows(recovery.keyId()));

        writeRevokedKeys(revocation(recovery.keyId(), recovery.keyId()));
        assertTrue(trust.keys().knows(recovery.keyId()));

        writeRevokedKeys(revocation(recovery.keyId(), spareRecovery.keyId()));
        assertEquals(Set.of(signing.keyId(), spareRecovery.keyId()), trust.keys().keyIds());
    }

    private static String revocation(String key, String by) {
        return "{\"format\":1,\"keys\":[\"" + key + "\"],\"revocations\":[{\"key\":\"" + key + "\",\"by\":[\"" + by + "\"]}]}";
    }

    private Path revokedKeysFile() {
        return files.root().resolve(UpdateFiles.REVOKED_KEYS);
    }

    private void writeRevokedKeys(String json) throws IOException {
        Files.createDirectories(files.root());
        Files.write(revokedKeysFile(), json.getBytes(StandardCharsets.UTF_8));
    }

    private void assertReason(Reason reason, byte[] envelope) {
        ReleaseVerificationException failure = assertThrows(ReleaseVerificationException.class, () -> trust.verify(envelope));
        assertEquals(reason, failure.reason());
    }
}
