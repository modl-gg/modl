package gg.modl.update;

import gg.modl.update.ReleaseVerificationException.Reason;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SignedRelease {
    public static final String ENVELOPE_FILE = "modl-release.json";
    public static final int MAX_ENVELOPE_BYTES = 16 * 1024;
    public static final int ENVELOPE_FORMAT = 1;
    public static final String ED25519 = "Ed25519";

    private static final int SIGNATURE_BYTES = 64;
    private static final String SIGNATURE_NOT_VALID = "The release signature is not valid";

    private final byte[] envelope;
    private final Set<String> verifiedKeyIds;
    private final Set<String> signerKeyIds;
    private final Set<String> hostCandidateSigners;
    private final KeyRevocations honoredRevocations;
    private final ReleaseManifest manifest;

    private SignedRelease(byte[] envelope, Set<String> verifiedKeyIds, Set<String> signerKeyIds, Set<String> hostCandidateSigners,
                          KeyRevocations honoredRevocations, ReleaseManifest manifest) {
        this.envelope = envelope;
        this.verifiedKeyIds = Collections.unmodifiableSet(verifiedKeyIds);
        this.signerKeyIds = Collections.unmodifiableSet(signerKeyIds);
        this.hostCandidateSigners = Collections.unmodifiableSet(hostCandidateSigners);
        this.honoredRevocations = honoredRevocations;
        this.manifest = manifest;
    }

    public static SignedRelease verify(byte[] envelope, ReleaseKeys keys) throws ReleaseVerificationException {
        if (envelope == null || envelope.length == 0 || envelope.length > MAX_ENVELOPE_BYTES) {
            throw new ReleaseVerificationException(Reason.INVALID_MANIFEST,
                "The release envelope is empty or larger than " + MAX_ENVELOPE_BYTES + " bytes");
        }
        JsonFields fields = new JsonFields(readEnvelope(envelope), "The release envelope");
        try {
            requireFormat(fields.integer("format"));
            byte[] payload = base64(fields.text("payload"), "payload");
            List<EnvelopeSignature> signatures = signatures(fields);
            SignatureChecks checks = SignatureChecks.of(signatures, keys, payload);
            Set<String> verified = checks.verified;
            ReleaseManifest manifest = ReleaseManifest.parse(payload);
            KeyRevocations honored = keys.revocationsHonored(verified, manifest.revokedKeys());
            Set<String> trusted = new LinkedHashSet<String>(verified);
            trusted.removeAll(honored.keys());
            for (String signer : trusted) {
                if (manifest.revokedKeys().contains(signer)) {
                    throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, "The release revokes the key that signed it");
                }
            }
            if (trusted.isEmpty()) {
                throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, "The release revokes every key that signed it");
            }
            Set<String> signers = new LinkedHashSet<String>();
            for (EnvelopeSignature signature : signatures) {
                signers.add(signature.keyId());
            }
            return new SignedRelease(envelope.clone(), trusted, signers, checks.hostCandidates(trusted, manifest.revokedKeys()), honored, manifest);
        } catch (InvalidJsonFieldException e) {
            throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, e.getMessage(), e);
        }
    }

    public static byte[] assemble(byte[] payload, List<EnvelopeSignature> signatures) {
        if (signatures.isEmpty()) {
            throw new IllegalArgumentException("A release envelope needs at least one signature");
        }
        EnvelopeSignature first = signatures.get(0);
        if (!ED25519.equals(first.algorithm())) {
            throw new IllegalArgumentException("The first release signature must be " + ED25519);
        }
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("format", ENVELOPE_FORMAT);
        json.put("keyId", first.keyId());
        json.put("payload", Base64.getEncoder().encodeToString(payload));
        json.put("signature", Base64.getEncoder().encodeToString(first.signature()));
        List<Object> all = new ArrayList<Object>();
        for (EnvelopeSignature signature : signatures) {
            all.add(signature.toJson());
        }
        json.put("signatures", all);
        byte[] envelope = Json.write(json);
        if (envelope.length > MAX_ENVELOPE_BYTES) {
            throw new IllegalArgumentException("The release envelope is larger than " + MAX_ENVELOPE_BYTES + " bytes");
        }
        return envelope;
    }

    private static void requireFormat(int format) throws ReleaseVerificationException {
        if (format > ENVELOPE_FORMAT) {
            throw new ReleaseVerificationException(Reason.UNSUPPORTED_FORMAT,
                "The release envelope has format " + format + ", which this modl does not read; update modl manually");
        }
        if (format != ENVELOPE_FORMAT) {
            throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, "The release envelope has an invalid format");
        }
    }

    private static List<EnvelopeSignature> signatures(JsonFields fields) throws InvalidJsonFieldException, ReleaseVerificationException {
        List<EnvelopeSignature> signatures = new ArrayList<EnvelopeSignature>();
        String legacyKey = fields.optionalText("keyId");
        if (legacyKey != null) {
            signatures.add(new EnvelopeSignature(checkedKeyId(legacyKey), ED25519, base64(fields.text("signature"), "signature")));
        }
        for (JsonFields entry : fields.optionalObjects("signatures")) {
            EnvelopeSignature signature = new EnvelopeSignature(checkedKeyId(entry.text("keyId")), entry.text("algorithm"),
                base64(entry.text("signature"), "signature"));
            if (!signatures.contains(signature)) {
                signatures.add(signature);
            }
        }
        if (signatures.isEmpty()) {
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE, "The release is not signed");
        }
        return signatures;
    }

    private static String checkedKeyId(String keyId) throws ReleaseVerificationException {
        if (!ReleaseManifest.KEY_ID.matcher(keyId).matches()) {
            throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, "The release envelope has an invalid key id");
        }
        return keyId;
    }

    private static Map<String, Object> readEnvelope(byte[] envelope) throws ReleaseVerificationException {
        try {
            return Json.readObject(envelope);
        } catch (IOException e) {
            throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, "The release envelope is not valid JSON (" + e.getMessage() + ")", e);
        }
    }

    private static byte[] base64(String text, String field) throws ReleaseVerificationException {
        try {
            return Base64.getDecoder().decode(text);
        } catch (IllegalArgumentException e) {
            throw new ReleaseVerificationException(Reason.INVALID_MANIFEST, "The release envelope " + field + " is not base64", e);
        }
    }

    private static void requireSignature(byte[] publicKey, byte[] payload, byte[] signature) throws ReleaseVerificationException {
        if (signature.length != SIGNATURE_BYTES) {
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE, "The release signature has the wrong length");
        }
        boolean valid;
        try {
            PublicKey key = KeyFactory.getInstance(ED25519).generatePublic(new X509EncodedKeySpec(publicKey));
            Signature verifier = Signature.getInstance(ED25519);
            verifier.initVerify(key);
            verifier.update(payload);
            valid = verifier.verify(signature);
        } catch (NoSuchAlgorithmException e) {
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE,
                "The release signature could not be checked (Ed25519 needs Java 15 or newer)", e);
        } catch (InvalidKeySpecException | InvalidKeyException e) {
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE, "The release key is not an Ed25519 public key", e);
        } catch (SignatureException e) {
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE, SIGNATURE_NOT_VALID, e);
        }
        if (!valid) {
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE, SIGNATURE_NOT_VALID);
        }
    }

    public byte[] envelope() {
        return envelope.clone();
    }

    public Set<String> verifiedKeyIds() {
        return verifiedKeyIds;
    }

    public KeyRevocations honoredRevocations() {
        return honoredRevocations;
    }

    public Set<String> signerKeyIds() {
        return signerKeyIds;
    }

    public boolean signedByAnyOf(Set<String> keyIds) {
        for (String signer : hostCandidateSigners) {
            if (keyIds.contains(signer)) {
                return true;
            }
        }
        return false;
    }

    public ReleaseManifest manifest() {
        return manifest;
    }

    public ReleaseVersion version() {
        return manifest.version();
    }

    private static final class SignatureChecks {
        private final Set<String> verified = new LinkedHashSet<String>();
        private final Set<String> failed = new LinkedHashSet<String>();
        private final Set<String> unverifiable = new LinkedHashSet<String>();
        private final Set<String> unreadable = new LinkedHashSet<String>();

        static SignatureChecks of(List<EnvelopeSignature> signatures, ReleaseKeys keys, byte[] payload) throws ReleaseVerificationException {
            SignatureChecks checks = new SignatureChecks();
            ReleaseVerificationException firstInvalid = null;
            for (EnvelopeSignature signature : signatures) {
                byte[] publicKey = keys.publicKey(signature.keyId());
                if (!ED25519.equals(signature.algorithm())) {
                    checks.unreadable.add(signature.keyId());
                    continue;
                }
                if (publicKey == null) {
                    checks.unverifiable.add(signature.keyId());
                    continue;
                }
                if (checks.verified.contains(signature.keyId())) {
                    continue;
                }
                try {
                    requireSignature(publicKey, payload, signature.signature());
                    checks.verified.add(signature.keyId());
                } catch (ReleaseVerificationException invalid) {
                    checks.failed.add(signature.keyId());
                    if (firstInvalid == null) {
                        firstInvalid = invalid;
                    }
                }
            }
            checks.failed.removeAll(checks.verified);
            if (!checks.verified.isEmpty()) {
                return checks;
            }
            if (firstInvalid != null) {
                throw firstInvalid;
            }
            Set<String> untrusted = new LinkedHashSet<String>(checks.unverifiable);
            untrusted.addAll(checks.unreadable);
            throw new ReleaseVerificationException(Reason.INVALID_SIGNATURE,
                "The release is signed with " + untrusted + ", which this modl does not trust");
        }

        Set<String> hostCandidates(Set<String> trusted, Set<String> revoked) {
            Set<String> candidates = new LinkedHashSet<String>(unverifiable);
            candidates.addAll(trusted);
            candidates.removeAll(failed);
            candidates.removeAll(revoked);
            return candidates;
        }
    }

    public static final class EnvelopeSignature {
        private final String keyId;
        private final String algorithm;
        private final byte[] signature;

        private EnvelopeSignature(String keyId, String algorithm, byte[] signature) {
            this.keyId = keyId;
            this.algorithm = algorithm;
            this.signature = signature.clone();
        }

        public static EnvelopeSignature ed25519(String keyId, byte[] signature) {
            if (!ReleaseManifest.KEY_ID.matcher(keyId).matches()) {
                throw new IllegalArgumentException("A release signature names an invalid key id");
            }
            return new EnvelopeSignature(keyId, ED25519, signature);
        }

        public String keyId() {
            return keyId;
        }

        public String algorithm() {
            return algorithm;
        }

        byte[] signature() {
            return signature.clone();
        }

        Map<String, Object> toJson() {
            Map<String, Object> json = new LinkedHashMap<String, Object>();
            json.put("keyId", keyId);
            json.put("algorithm", algorithm);
            json.put("signature", Base64.getEncoder().encodeToString(signature));
            return json;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (!(other instanceof EnvelopeSignature)) {
                return false;
            }
            EnvelopeSignature that = (EnvelopeSignature) other;
            return keyId.equals(that.keyId) && algorithm.equals(that.algorithm) && Arrays.equals(signature, that.signature);
        }

        @Override
        public int hashCode() {
            return keyId.hashCode() * 31 + Arrays.hashCode(signature);
        }
    }
}
