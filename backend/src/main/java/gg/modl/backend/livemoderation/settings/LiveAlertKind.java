package gg.modl.backend.livemoderation.settings;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public enum LiveAlertKind {
    SELF_HARM("self-harm"),
    THREATS("threats");

    private final String outcomeTarget;

    LiveAlertKind(String outcomeTarget) {
        this.outcomeTarget = outcomeTarget;
    }

    public String outcomeTarget() {
        return outcomeTarget;
    }

    public boolean covers(String category) {
        return switch (this) {
            case SELF_HARM -> category.startsWith("self-harm");
            case THREATS -> category.endsWith("/threatening") || "violence".equals(category);
        };
    }

    public static Set<LiveAlertKind> of(@Nullable String outcomeTarget, @Nullable String category) {
        return Arrays.stream(values())
            .filter(kind -> kind.outcomeTarget.equals(outcomeTarget) || (category != null && kind.covers(category)))
            .collect(Collectors.toUnmodifiableSet());
    }
}
