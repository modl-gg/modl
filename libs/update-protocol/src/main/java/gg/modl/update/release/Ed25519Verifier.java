package gg.modl.update.release;

import org.jspecify.annotations.Nullable;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

final class Ed25519Verifier {
    static final int KEY_BYTES = 32;
    static final int SIGNATURE_BYTES = 64;

    private static final BigInteger TWO = BigInteger.valueOf(2);
    private static final BigInteger FIELD = TWO.pow(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger ORDER = TWO.pow(252).add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger CURVE_D = BigInteger.valueOf(-121665).multiply(inverse(BigInteger.valueOf(121666))).mod(FIELD);
    private static final BigInteger SQUARE_ROOT_OF_MINUS_ONE = TWO.modPow(FIELD.subtract(BigInteger.ONE).shiftRight(2), FIELD);
    private static final BigInteger SQUARE_ROOT_EXPONENT = FIELD.add(BigInteger.valueOf(3)).shiftRight(3);
    private static final int SIGN_BIT = 0x80;
    private static final Point NEUTRAL = Point.affine(BigInteger.ZERO, BigInteger.ONE);
    private static final Point BASE = basePoint();

    private Ed25519Verifier() {
    }

    static boolean verify(byte[] publicKey, byte[] message, byte[] signature) {
        if (publicKey.length != KEY_BYTES || signature.length != SIGNATURE_BYTES) {
            return false;
        }
        byte[] encodedR = Arrays.copyOf(signature, KEY_BYTES);
        BigInteger scalar = littleEndian(Arrays.copyOfRange(signature, KEY_BYTES, SIGNATURE_BYTES));
        Point key = decode(publicKey);
        if (key == null || scalar.compareTo(ORDER) >= 0) {
            return false;
        }
        BigInteger challenge = littleEndian(sha512(encodedR, publicKey, message)).mod(ORDER);
        Point expected = BASE.times(scalar).plus(key.negated().times(challenge));
        return Arrays.equals(expected.encoded(), encodedR);
    }

    private static Point basePoint() {
        BigInteger y = BigInteger.valueOf(4).multiply(inverse(BigInteger.valueOf(5))).mod(FIELD);
        BigInteger x = recoverX(y, false);
        if (x == null) {
            throw new IllegalStateException("The Ed25519 base point is not on the curve");
        }
        return Point.affine(x, y);
    }

    private static @Nullable Point decode(byte[] encoded) {
        byte[] bytes = encoded.clone();
        boolean oddX = (bytes[KEY_BYTES - 1] & SIGN_BIT) != 0;
        bytes[KEY_BYTES - 1] &= (byte) ~SIGN_BIT;
        BigInteger y = littleEndian(bytes);
        if (y.compareTo(FIELD) >= 0) {
            return null;
        }
        BigInteger x = recoverX(y, oddX);
        return x == null ? null : Point.affine(x, y);
    }

    private static @Nullable BigInteger recoverX(BigInteger y, boolean odd) {
        BigInteger ySquared = y.multiply(y).mod(FIELD);
        BigInteger numerator = ySquared.subtract(BigInteger.ONE).mod(FIELD);
        BigInteger denominator = CURVE_D.multiply(ySquared).add(BigInteger.ONE).mod(FIELD);
        BigInteger xSquared = numerator.multiply(inverse(denominator)).mod(FIELD);
        BigInteger x = xSquared.modPow(SQUARE_ROOT_EXPONENT, FIELD);
        if (!x.multiply(x).mod(FIELD).equals(xSquared)) {
            x = x.multiply(SQUARE_ROOT_OF_MINUS_ONE).mod(FIELD);
        }
        if (!x.multiply(x).mod(FIELD).equals(xSquared) || (x.signum() == 0 && odd)) {
            return null;
        }
        return x.testBit(0) == odd ? x : FIELD.subtract(x);
    }

    private static BigInteger inverse(BigInteger value) {
        return value.modPow(FIELD.subtract(TWO), FIELD);
    }

    private static BigInteger littleEndian(byte[] bytes) {
        byte[] reversed = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            reversed[i] = bytes[bytes.length - 1 - i];
        }
        return new BigInteger(1, reversed);
    }

    private static byte[] sha512(byte[]... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-512");
            for (byte[] part : parts) {
                digest.update(part);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("This Java has no SHA-512", missing);
        }
    }

    private static final class Point {
        private final BigInteger x;
        private final BigInteger y;
        private final BigInteger z;
        private final BigInteger t;

        private Point(BigInteger x, BigInteger y, BigInteger z, BigInteger t) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.t = t;
        }

        static Point affine(BigInteger x, BigInteger y) {
            return new Point(x, y, BigInteger.ONE, x.multiply(y).mod(FIELD));
        }

        Point plus(Point other) {
            BigInteger a = y.subtract(x).multiply(other.y.subtract(other.x)).mod(FIELD);
            BigInteger b = y.add(x).multiply(other.y.add(other.x)).mod(FIELD);
            BigInteger c = t.multiply(TWO).multiply(CURVE_D).multiply(other.t).mod(FIELD);
            BigInteger d = z.multiply(TWO).multiply(other.z).mod(FIELD);
            BigInteger e = b.subtract(a);
            BigInteger f = d.subtract(c);
            BigInteger g = d.add(c);
            BigInteger h = b.add(a);
            return new Point(e.multiply(f).mod(FIELD), g.multiply(h).mod(FIELD), f.multiply(g).mod(FIELD), e.multiply(h).mod(FIELD));
        }

        Point negated() {
            return new Point(FIELD.subtract(x), y, z, FIELD.subtract(t));
        }

        Point times(BigInteger scalar) {
            Point product = NEUTRAL;
            for (int bit = scalar.bitLength() - 1; bit >= 0; bit--) {
                product = product.plus(product);
                if (scalar.testBit(bit)) {
                    product = product.plus(this);
                }
            }
            return product;
        }

        byte[] encoded() {
            BigInteger inverseZ = inverse(z);
            BigInteger affineX = x.multiply(inverseZ).mod(FIELD);
            BigInteger affineY = y.multiply(inverseZ).mod(FIELD);
            byte[] encoded = new byte[KEY_BYTES];
            byte[] bigEndian = affineY.toByteArray();
            for (int i = 0; i < bigEndian.length && i < KEY_BYTES; i++) {
                encoded[i] = bigEndian[bigEndian.length - 1 - i];
            }
            if (affineX.testBit(0)) {
                encoded[KEY_BYTES - 1] |= (byte) SIGN_BIT;
            }
            return encoded;
        }
    }
}
