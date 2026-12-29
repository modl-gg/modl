package gg.modl.update;

import gg.modl.update.host.BuildContract;
import gg.modl.update.json.Json;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.Hex;
import gg.modl.update.release.ReleaseKeyRole;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.ReleaseManifestWriter;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.release.SignedRelease.EnvelopeSignature;
import gg.modl.update.version.ReleaseVersion;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TestReleases {
    public static final String PLACEHOLDER_SHA256 = repeat('b', 64);
    public static final String COMMIT = repeat('c', 40);
    public static final Instant PUBLISHED_AT = Instant.parse("2026-12-01T12:00:00Z");
    public static final String IMAGE_REPOSITORY = "ghcr.io/modl-gg/modl";

    private final KeyPair pair;

    private TestReleases(KeyPair pair) {
        this.pair = pair;
    }

    public static TestReleases create() {
        try {
            return new TestReleases(KeyPairGenerator.getInstance(SignedRelease.ED25519).generateKeyPair());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This JVM cannot generate Ed25519 keys", e);
        }
    }

    public String publicKeyBase64() {
        return Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
    }

    public String keyLine(ReleaseKeyRole role) {
        return role.token() + " " + publicKeyBase64();
    }

    public ReleaseKeys keys() {
        return ReleaseKeys.parse(keyLine(ReleaseKeyRole.RECOVERY));
    }

    public static ReleaseKeys keys(TestReleases signing, TestReleases recovery) {
        return ReleaseKeys.parse(signing.keyLine(ReleaseKeyRole.SIGNING) + "\n" + recovery.keyLine(ReleaseKeyRole.RECOVERY));
    }

    public String keyId() {
        return ReleaseKeys.keyId(pair.getPublic().getEncoded());
    }

    public static ReleaseManifestWriter manifest(String version) {
        return manifest(version, Collections.<ArtifactKind, byte[]>emptyMap());
    }

    public static ReleaseManifestWriter manifest(String version, Map<ArtifactKind, byte[]> contents) {
        ReleaseManifestWriter writer = ReleaseManifestWriter.forVersion(ReleaseVersion.parse(version))
            .commit(COMMIT)
            .publishedAt(PUBLISHED_AT)
            .minUpgradeFrom(ReleaseVersion.parse("3.0.0-rc.1"))
            .minJava(BuildContract.MIN_JAVA)
            .image(IMAGE_REPOSITORY, "sha256:" + PLACEHOLDER_SHA256);
        Map<ArtifactKind, byte[]> given = new EnumMap<ArtifactKind, byte[]>(ArtifactKind.class);
        given.putAll(contents);
        for (ArtifactKind kind : ArtifactKind.values()) {
            byte[] bytes = given.get(kind);
            if (bytes == null) {
                writer.artifact(kind, PLACEHOLDER_SHA256, 10);
            } else {
                writer.artifact(kind, sha256(bytes), bytes.length);
            }
        }
        return writer;
    }

    public byte[] sign(byte[] payload) {
        try {
            Signature signer = Signature.getInstance(SignedRelease.ED25519);
            signer.initSign(pair.getPrivate());
            signer.update(payload);
            return signer.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The test release could not be signed", e);
        }
    }

    public byte[] envelope(ReleaseManifestWriter manifest) {
        return envelope(manifest.write());
    }

    public byte[] envelope(byte[] payload) {
        return SignedRelease.assemble(payload, Collections.singletonList(EnvelopeSignature.ed25519(keyId(), sign(payload))));
    }

    public static byte[] envelopeSignedBy(byte[] payload, List<TestReleases> signers) {
        EnvelopeSignature[] signatures = new EnvelopeSignature[signers.size()];
        for (int i = 0; i < signatures.length; i++) {
            TestReleases signer = signers.get(i);
            signatures[i] = EnvelopeSignature.ed25519(signer.keyId(), signer.sign(payload));
        }
        return SignedRelease.assemble(payload, Arrays.asList(signatures));
    }

    public static byte[] legacyEnvelope(byte[] payload, byte[] signature, String keyId, int format) {
        Map<String, Object> envelope = new LinkedHashMap<String, Object>();
        envelope.put("format", format);
        envelope.put("keyId", keyId);
        envelope.put("payload", Base64.getEncoder().encodeToString(payload));
        envelope.put("signature", Base64.getEncoder().encodeToString(signature));
        return Json.write(envelope);
    }

    public static Map<String, Object> readJson(byte[] json) {
        try {
            return Json.readObject(json);
        } catch (IOException e) {
            throw new IllegalArgumentException("Not a JSON object", e);
        }
    }

    public static byte[] writeJson(Map<String, ?> json) {
        return Json.write(json);
    }

    public static String sha256(byte[] bytes) {
        try {
            return Hex.encode(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }

    private static String repeat(char character, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, character);
        return new String(chars);
    }
}
