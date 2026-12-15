package gg.modl.update;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ReleaseKeysCheck {
    private static final Set<String> ARGUMENTS = Set.of("keys", "report");

    private ReleaseKeysCheck() {
    }

    public static void main(String[] args) {
        System.exit(ReleaseTools.run(ReleaseKeysCheck::check, args, System.out, System.err));
    }

    static String check(String[] args) throws ReleaseToolException, IOException {
        ToolArguments arguments = ToolArguments.parse(args, ARGUMENTS);
        Path file = arguments.path("keys");
        ReleaseKeys keys;
        try {
            keys = ReleaseKeys.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IllegalStateException e) {
            throw new ReleaseToolException(file + ": " + e.getMessage());
        }
        for (Map.Entry<String, byte[]> key : keys.publicKeys().entrySet()) {
            requireEd25519(file, key.getKey(), key.getValue());
        }
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, ReleaseKeyRole> key : keys.roles().entrySet()) {
            lines.add(key.getKey() + " " + key.getValue().token());
        }
        String report = keys.isEmpty() ? file + " lists no release keys, so this build offers no updates"
            : file + " lists " + String.join(", ", lines);
        Path output = arguments.path("report").toAbsolutePath();
        Path parent = output.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(output, (report + "\n").getBytes(StandardCharsets.UTF_8));
        return report;
    }

    private static void requireEd25519(Path file, String keyId, byte[] der) throws ReleaseToolException {
        try {
            KeyFactory.getInstance(SignedRelease.ED25519).generatePublic(new X509EncodedKeySpec(der));
        } catch (GeneralSecurityException e) {
            throw new ReleaseToolException(file + ": the key " + keyId + " is not an Ed25519 public key");
        }
    }
}
