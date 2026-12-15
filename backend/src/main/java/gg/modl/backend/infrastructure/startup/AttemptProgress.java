package gg.modl.backend.infrastructure.startup;

import java.time.Duration;

@FunctionalInterface
public interface AttemptProgress {
    AttemptProgress NONE = budget -> {
    };

    void report(Duration nextReportWithin);
}
