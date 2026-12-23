package gg.modl.backend.instance;

import gg.modl.backend.infrastructure.proto.ProtoFieldRules;
import gg.modl.proto.modl.v1.PatchGeneralSettingsRequest;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class ServerNames {
    public static final int MAX_LENGTH =
        ProtoFieldRules.maxLength(PatchGeneralSettingsRequest.getDescriptor(), "server_display_name");

    private ServerNames() {
    }

    public static Optional<String> trimmed(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(name.trim());
    }

    public static boolean fits(String name) {
        return name.codePointCount(0, name.length()) <= MAX_LENGTH;
    }

    public static Optional<String> normalize(@Nullable String name) {
        return trimmed(name).map(ServerNames::cut);
    }

    private static String cut(String name) {
        return fits(name) ? name : name.substring(0, name.offsetByCodePoints(0, MAX_LENGTH)).trim();
    }
}
