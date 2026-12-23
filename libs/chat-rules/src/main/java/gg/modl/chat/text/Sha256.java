package gg.modl.chat.text;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class Sha256 {
    private static final String ALGORITHM = "SHA-256";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final int NIBBLE = 4;
    private static final int NIBBLE_MASK = 0xF;

    private Sha256() {
    }

    public static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK has no " + ALGORITHM, e);
        }
    }

    public static String hex(byte[] data) {
        return hexOf(newDigest().digest(data));
    }

    public static String hex(String text) {
        return hex(text.getBytes(StandardCharsets.UTF_8));
    }

    public static String hexOf(byte[] digest) {
        char[] hex = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            hex[2 * i] = HEX[(digest[i] >> NIBBLE) & NIBBLE_MASK];
            hex[2 * i + 1] = HEX[digest[i] & NIBBLE_MASK];
        }
        return new String(hex);
    }
}
