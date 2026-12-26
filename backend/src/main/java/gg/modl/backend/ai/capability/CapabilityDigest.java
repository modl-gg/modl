package gg.modl.backend.ai.capability;

import gg.modl.backend.infrastructure.util.DigestUtils;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class CapabilityDigest {
    private static final byte SEPARATOR = 0;

    private CapabilityDigest() {
    }

    public static String of(String... parts) {
        MessageDigest sha256 = DigestUtils.sha256();
        for (String part : parts) {
            sha256.update(part.getBytes(StandardCharsets.UTF_8));
            sha256.update(SEPARATOR);
        }
        return HexFormat.of().formatHex(sha256.digest());
    }
}
