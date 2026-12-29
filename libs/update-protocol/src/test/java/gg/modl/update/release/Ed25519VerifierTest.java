package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class Ed25519VerifierTest {
    private static final BigInteger ORDER = BigInteger.TWO.pow(252).add(new BigInteger("27742317777372353535851937790883648493"));

    @ParameterizedTest
    @CsvSource({
        "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a, '',"
            + "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c, 72,"
            + "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
        "fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025, af82,"
            + "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a"
    })
    void acceptsTheVectorsOfRfc8032(String publicKey, String message, String signature) {
        assertTrue(Ed25519Verifier.verify(bytes(publicKey), bytes(message), bytes(signature)));
    }

    @Test
    void agreesWithTheJdkOnValidAndChangedSignatures() throws Exception {
        Random random = new Random(7);
        for (int round = 0; round < 20; round++) {
            KeyPair pair = KeyPairGenerator.getInstance(SignedRelease.ED25519).generateKeyPair();
            byte[] message = new byte[random.nextInt(400)];
            random.nextBytes(message);
            byte[] signature = signed(pair, message);
            byte[] key = Ed25519Signatures.rawKey(pair.getPublic().getEncoded());

            assertTrue(Ed25519Verifier.verify(key, message, signature));
            assertTrue(Ed25519Signatures.valid(pair.getPublic().getEncoded(), message, signature));

            byte[] changed = signature.clone();
            changed[random.nextInt(changed.length)] ^= (byte) (1 << random.nextInt(8));
            assertFalse(Ed25519Verifier.verify(key, message, changed));
            assertFalse(Ed25519Verifier.verify(key, Arrays.copyOf(message, message.length + 1), signature));
        }
    }

    @Test
    void refusesASecondFormOfTheSameSignature() throws Exception {
        KeyPair pair = KeyPairGenerator.getInstance(SignedRelease.ED25519).generateKeyPair();
        byte[] message = "modl".getBytes(StandardCharsets.UTF_8);
        byte[] signature = signed(pair, message);
        byte[] scalar = Arrays.copyOfRange(signature, 32, 64);
        byte[] shifted = littleEndian(fromLittleEndian(scalar).add(ORDER));
        byte[] malleable = Arrays.copyOf(signature, 64);
        System.arraycopy(shifted, 0, malleable, 32, 32);

        assertFalse(Ed25519Verifier.verify(Ed25519Signatures.rawKey(pair.getPublic().getEncoded()), message, malleable));
    }

    @Test
    void refusesKeysAndSignaturesOfTheWrongShape() {
        assertFalse(Ed25519Verifier.verify(new byte[31], new byte[0], new byte[64]));
        assertFalse(Ed25519Verifier.verify(new byte[32], new byte[0], new byte[63]));
        byte[] notOnTheCurve = new byte[32];
        notOnTheCurve[0] = 2;
        assertFalse(Ed25519Verifier.verify(notOnTheCurve, new byte[0], new byte[64]));
        byte[] fieldOrLarger = new byte[32];
        Arrays.fill(fieldOrLarger, (byte) 0xff);
        assertFalse(Ed25519Verifier.verify(fieldOrLarger, new byte[0], new byte[64]));
    }

    private static byte[] signed(KeyPair pair, byte[] message) throws Exception {
        Signature signer = Signature.getInstance(SignedRelease.ED25519);
        signer.initSign(pair.getPrivate());
        signer.update(message);
        byte[] signature = signer.sign();
        assertEquals(64, signature.length);
        return signature;
    }

    private static BigInteger fromLittleEndian(byte[] bytes) {
        byte[] reversed = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            reversed[i] = bytes[bytes.length - 1 - i];
        }
        return new BigInteger(1, reversed);
    }

    private static byte[] littleEndian(BigInteger value) {
        byte[] bigEndian = value.toByteArray();
        byte[] bytes = new byte[32];
        for (int i = 0; i < bigEndian.length && i < 32; i++) {
            bytes[i] = bigEndian[bigEndian.length - 1 - i];
        }
        return bytes;
    }

    private static byte[] bytes(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }
}
