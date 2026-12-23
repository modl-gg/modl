package gg.modl.backend.ai.capability;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class CapabilityAudit {
    private CapabilityAudit() {
    }

    public static String keyChange(@Nullable String previous, @Nullable String next) {
        if (next == null) {
            return "API key removed";
        }
        return previous == null ? "API key added" : "API key replaced";
    }

    public static Optional<String> keyPart(@Nullable String previous, @Nullable String next) {
        return Objects.equals(previous, next) ? Optional.empty() : Optional.of(keyChange(previous, next));
    }

    public static Optional<String> valuePart(String field, @Nullable Object previous, @Nullable Object next) {
        if (Objects.equals(previous, next)) {
            return Optional.empty();
        }
        return Optional.of(next == null ? field + " removed" : field + " set to " + next);
    }

    public static Optional<String> sentence(String prefix, List<String> parts) {
        return parts.isEmpty() ? Optional.empty() : Optional.of(prefix + ": " + String.join(", ", parts));
    }
}
