package gg.modl.update.release;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public final class ReleaseManifestTool {
    private static final Set<String> ARGUMENTS = Set.of("version", "artifacts", "min-java", "commit", "published-at",
        "image-repository", "image-digest", "critical", "min-upgrade-from", "requires-host", "requires-launcher", "revoke-keys", "output");

    private ReleaseManifestTool() {
    }

    public static void main(String[] args) {
        System.exit(ReleaseTools.run(ReleaseManifestTool::write, args, System.out, System.err));
    }

    static String write(String[] args) throws ReleaseToolException, IOException {
        ToolArguments arguments = ToolArguments.parse(args, ARGUMENTS);
        ReleaseVersion version = arguments.version("version");
        Path artifacts = arguments.path("artifacts");
        ReleaseManifestWriter writer = ReleaseManifestWriter.forVersion(version)
            .commit(arguments.required("commit"))
            .publishedAt(instant(arguments.required("published-at")))
            .critical(flag(arguments.required("critical")))
            .minUpgradeFrom(arguments.version("min-upgrade-from"))
            .minJava(number(arguments.required("min-java")))
            .minHostVersion(arguments.optionalVersion("requires-host"))
            .minLauncherVersion(arguments.optionalVersion("requires-launcher"))
            .image(arguments.required("image-repository"), arguments.required("image-digest"));
        for (String keyId : keyIds(arguments.optional("revoke-keys"))) {
            writer.revokeKey(keyId);
        }
        for (ArtifactKind kind : ArtifactKind.values()) {
            Path file = artifacts.resolve(kind.fileName(version));
            if (!Files.isRegularFile(file)) {
                throw new ReleaseToolException(file + " is missing, so the release has no " + kind.manifestKey() + " artifact");
            }
            writer.artifact(kind, ArtifactFiles.sha256(file), Files.size(file));
        }
        byte[] manifest = writer.write();
        Path output = arguments.path("output").toAbsolutePath();
        Path parent = output.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(output, manifest);
        return "Wrote the release manifest of modl " + version + " to " + output + " (SHA-256 "
            + ArtifactFiles.hex(ArtifactFiles.newDigest().digest(manifest)) + ")";
    }

    private static List<String> keyIds(@Nullable String text) throws ReleaseToolException {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        List<String> keyIds = Arrays.asList(text.split(",", -1));
        for (String keyId : keyIds) {
            if (!ReleaseManifest.KEY_ID.matcher(keyId).matches()) {
                throw new ReleaseToolException("--revoke-keys names \"" + keyId + "\", which is not a key id of "
                    + ReleaseKeys.KEY_ID_LENGTH + " lowercase hex characters");
            }
        }
        return keyIds;
    }

    private static Instant instant(String text) throws ReleaseToolException {
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            throw new ReleaseToolException("--published-at " + text + " is not a UTC time such as 2026-12-01T12:00:00Z");
        }
    }

    private static boolean flag(String text) throws ReleaseToolException {
        if (!"true".equals(text) && !"false".equals(text)) {
            throw new ReleaseToolException("--critical must be true or false");
        }
        return Boolean.parseBoolean(text);
    }

    private static int number(String text) throws ReleaseToolException {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new ReleaseToolException("--min-java " + text + " is not a Java release");
        }
    }
}
