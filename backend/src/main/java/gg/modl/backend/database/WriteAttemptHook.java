package gg.modl.backend.database;

import java.time.Duration;

@FunctionalInterface
public interface WriteAttemptHook {
    WriteAttemptHook NONE = attempt -> {
    };

    void beforeCommit(int attempt);

    default Duration pauseBeforeRetry(RuntimeException conflict, Duration planned) {
        return planned;
    }
}
