package gg.modl.backend.livemoderation.settings;

import java.util.Objects;

public record LiveEscalationPolicy(boolean enabled, LiveUsageLimits limits, int contextLines, int contextSeconds) {
    public static final LiveEscalationPolicy DEFAULTS = new LiveEscalationPolicy(false, LiveUsageLimits.DEFAULTS, 20, 120);

    public LiveEscalationPolicy {
        limits = Objects.requireNonNullElse(limits, LiveUsageLimits.DEFAULTS);
        contextLines = Math.max(1, Math.min(100, contextLines));
        contextSeconds = Math.max(10, Math.min(600, contextSeconds));
    }
}
