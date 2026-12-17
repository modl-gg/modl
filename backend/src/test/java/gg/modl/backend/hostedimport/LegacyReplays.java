package gg.modl.backend.hostedimport;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class LegacyReplays {
    private static final byte[] MINECRAFT_VERSION = "1.8.8".getBytes(StandardCharsets.US_ASCII);

    private LegacyReplays() {
    }

    public static byte[] minimal(int version) {
        ByteBuffer file = ByteBuffer.allocate(4 + Short.BYTES + Long.BYTES + Short.BYTES + MINECRAFT_VERSION.length + 5 * Integer.BYTES);
        file.put("MODL".getBytes(StandardCharsets.US_ASCII)).putShort((short) version).putLong(0)
            .putShort((short) MINECRAFT_VERSION.length).put(MINECRAFT_VERSION)
            .putInt(0).putInt(0).putInt(0).putInt(64).putInt(0);
        return file.array();
    }
}
