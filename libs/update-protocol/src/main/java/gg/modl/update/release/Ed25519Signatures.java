package gg.modl.update.release;

import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

final class Ed25519Signatures {
    static final String ALGORITHM = "Ed25519";
    private static final byte[] X509_PREFIX = {0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00};

    private Ed25519Signatures() {
    }

    static boolean valid(byte[] x509Key, byte[] payload, byte[] signature) throws InvalidKeyException, SignatureException {
        KeyFactory keys;
        Signature verifier;
        try {
            keys = KeyFactory.getInstance(ALGORITHM);
            verifier = Signature.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException beforeJava15) {
            return Ed25519Verifier.verify(rawKey(x509Key), payload, signature);
        }
        PublicKey key;
        try {
            key = keys.generatePublic(new X509EncodedKeySpec(x509Key));
        } catch (InvalidKeySpecException e) {
            throw new InvalidKeyException("Not an Ed25519 public key", e);
        }
        verifier.initVerify(key);
        verifier.update(payload);
        return verifier.verify(signature);
    }

    static byte[] rawKey(byte[] x509Key) throws InvalidKeyException {
        boolean ed25519 = x509Key.length == X509_PREFIX.length + Ed25519Verifier.KEY_BYTES
            && Arrays.equals(Arrays.copyOf(x509Key, X509_PREFIX.length), X509_PREFIX);
        if (!ed25519) {
            throw new InvalidKeyException("Not an Ed25519 public key");
        }
        return Arrays.copyOfRange(x509Key, X509_PREFIX.length, x509Key.length);
    }
}
