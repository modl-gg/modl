package gg.modl.backend.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

public enum ImageFormat {
    PNG("image/png", ".png", Signature.at(0, new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})),
    JPEG("image/jpeg", ".jpg", Signature.at(0, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})),
    GIF87A("image/gif", ".gif", Signature.ascii(0, "GIF87a")),
    GIF89A("image/gif", ".gif", Signature.ascii(0, "GIF89a")),
    WEBP("image/webp", ".webp", Signature.ascii(0, "RIFF"), Signature.ascii(8, "WEBP"));

    public static final int HEADER_BYTES = 12;

    private final String contentType;
    private final String extension;
    private final Signature[] signatures;

    ImageFormat(String contentType, String extension, Signature... signatures) {
        this.contentType = contentType;
        this.extension = extension;
        this.signatures = signatures;
    }

    public static Optional<ImageFormat> detect(InputStream data) throws IOException {
        return detect(data.readNBytes(HEADER_BYTES));
    }

    public static Optional<ImageFormat> detect(byte[] header) {
        return Arrays.stream(values())
            .filter(format -> format.matches(header))
            .findFirst();
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    private boolean matches(byte[] header) {
        return Arrays.stream(signatures).allMatch(signature -> signature.matches(header));
    }

    private static final class Signature {
        private final int offset;
        private final byte[] bytes;

        private Signature(int offset, byte[] bytes) {
            this.offset = offset;
            this.bytes = bytes.clone();
        }

        static Signature at(int offset, byte[] bytes) {
            return new Signature(offset, bytes);
        }

        static Signature ascii(int offset, String text) {
            return new Signature(offset, text.getBytes(StandardCharsets.US_ASCII));
        }

        boolean matches(byte[] header) {
            int end = offset + bytes.length;
            return header.length >= end && Arrays.equals(header, offset, end, bytes, 0, bytes.length);
        }
    }
}
