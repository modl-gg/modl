package gg.modl.backend.livemoderation.settings;

import java.util.Optional;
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

    public static Optional<LiveAlertKind> ofTarget(@Nullable String target) {
        for (LiveAlertKind kind : values()) {
            if (kind.outcomeTarget.equals(target)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
