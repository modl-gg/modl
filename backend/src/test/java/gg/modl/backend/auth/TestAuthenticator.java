package gg.modl.backend.auth;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

final class TestAuthenticator {
    private static final byte[] CREDENTIAL_ID = {1, 2, 3};
    private static final int USER_PRESENT_AND_VERIFIED = 0x05;
    private static final int ATTESTED_CREDENTIAL = 0x40;
    private static final int COORDINATE_BYTES = 32;

    private final KeyPair keyPair;
    private final String relyingPartyId;
    private final String origin;

    TestAuthenticator(String relyingPartyId, String origin) throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        this.keyPair = generator.generateKeyPair();
        this.relyingPartyId = relyingPartyId;
        this.origin = origin;
    }

    String credentialId() {
        return base64Url(CREDENTIAL_ID);
    }

    byte[] publicKeyCose() {
        ECPublicKey publicKey = (ECPublicKey) keyPair.getPublic();
        ByteArrayOutputStream cose = new ByteArrayOutputStream();
        cose.writeBytes(new byte[] {(byte) 0xA5, 0x01, 0x02, 0x03, 0x26, 0x20, 0x01, 0x21, 0x58, COORDINATE_BYTES});
        cose.writeBytes(coordinate(publicKey.getW().getAffineX()));
        cose.writeBytes(new byte[] {0x22, 0x58, COORDINATE_BYTES});
        cose.writeBytes(coordinate(publicKey.getW().getAffineY()));
        return cose.toByteArray();
    }

    String assertion(String challenge, byte[] userHandle) throws GeneralSecurityException {
        byte[] authenticatorData = authenticatorData(USER_PRESENT_AND_VERIFIED, new byte[0]);
        byte[] clientData = clientData("webauthn.get", challenge);
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(keyPair.getPrivate());
        signer.update(authenticatorData);
        signer.update(sha256(clientData));
        return "{\"type\":\"public-key\",\"id\":\"" + credentialId() + "\",\"rawId\":\"" + credentialId() + "\",\"response\":{"
            + "\"authenticatorData\":\"" + base64Url(authenticatorData) + "\","
            + "\"clientDataJSON\":\"" + base64Url(clientData) + "\","
            + "\"signature\":\"" + base64Url(signer.sign()) + "\","
            + "\"userHandle\":\"" + base64Url(userHandle) + "\"},"
            + "\"clientExtensionResults\":{}}";
    }

    String registration(String challenge) throws GeneralSecurityException {
        ByteArrayOutputStream credential = new ByteArrayOutputStream();
        credential.writeBytes(new byte[16]);
        credential.writeBytes(new byte[] {0x00, (byte) CREDENTIAL_ID.length});
        credential.writeBytes(CREDENTIAL_ID);
        credential.writeBytes(publicKeyCose());
        byte[] authenticatorData = authenticatorData(USER_PRESENT_AND_VERIFIED | ATTESTED_CREDENTIAL, credential.toByteArray());
        ByteArrayOutputStream attestation = new ByteArrayOutputStream();
        attestation.write(0xA3);
        attestation.writeBytes(cborText("fmt"));
        attestation.writeBytes(cborText("none"));
        attestation.writeBytes(cborText("attStmt"));
        attestation.write(0xA0);
        attestation.writeBytes(cborText("authData"));
        attestation.writeBytes(new byte[] {0x58, (byte) authenticatorData.length});
        attestation.writeBytes(authenticatorData);
        return "{\"type\":\"public-key\",\"id\":\"" + credentialId() + "\",\"rawId\":\"" + credentialId() + "\",\"response\":{"
            + "\"attestationObject\":\"" + base64Url(attestation.toByteArray()) + "\","
            + "\"clientDataJSON\":\"" + base64Url(clientData("webauthn.create", challenge)) + "\"},"
            + "\"clientExtensionResults\":{}}";
    }

    private byte[] authenticatorData(int flags, byte[] attestedCredential) throws GeneralSecurityException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.writeBytes(sha256(relyingPartyId.getBytes(StandardCharsets.UTF_8)));
        data.write(flags);
        data.writeBytes(new byte[4]);
        data.writeBytes(attestedCredential);
        return data.toByteArray();
    }

    private byte[] clientData(String type, String challenge) {
        return ("{\"type\":\"" + type + "\",\"challenge\":\"" + challenge + "\",\"origin\":\"" + origin + "\",\"crossOrigin\":false}")
            .getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] cborText(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        byte[] encoded = new byte[bytes.length + 1];
        encoded[0] = (byte) (0x60 + bytes.length);
        System.arraycopy(bytes, 0, encoded, 1, bytes.length);
        return encoded;
    }

    private static byte[] coordinate(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length == COORDINATE_BYTES) {
            return bytes;
        }
        byte[] padded = new byte[COORDINATE_BYTES];
        int copied = Math.min(bytes.length, COORDINATE_BYTES);
        System.arraycopy(bytes, bytes.length - copied, padded, COORDINATE_BYTES - copied, copied);
        return padded;
    }

    private static byte[] sha256(byte[] value) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(value);
    }

    static byte[] userHandleOf(String email) throws GeneralSecurityException {
        return sha256(email.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64Url(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
