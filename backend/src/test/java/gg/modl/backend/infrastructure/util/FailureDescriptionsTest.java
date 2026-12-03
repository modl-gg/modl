package gg.modl.backend.infrastructure.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class FailureDescriptionsTest {

    @Test
    void stopsOnACauseCycleWithTheLastMessage() {
        RuntimeException outer = new RuntimeException("outer");
        IllegalStateException inner = new IllegalStateException("inner", outer);
        outer.initCause(inner);

        assertEquals("inner", assertTimeoutPreemptively(Duration.ofSeconds(5), () -> FailureDescriptions.describe(outer)));
    }

    @Test
    void prefersTheMessageOfAModlFailure() {
        RuntimeException failure = new RuntimeException("wrapper", new ModlFailure("modl reason", new IllegalStateException("root")));

        assertEquals("modl reason", FailureDescriptions.describe(failure));
    }

    @Test
    void namesTheFailureClassWhenNoMessageExists() {
        RuntimeException failure = new RuntimeException(null, new IllegalStateException());

        assertEquals("RuntimeException", FailureDescriptions.describe(failure));
    }

    private static final class ModlFailure extends RuntimeException {
        private ModlFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
