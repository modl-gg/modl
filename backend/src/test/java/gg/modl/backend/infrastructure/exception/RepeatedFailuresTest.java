package gg.modl.backend.infrastructure.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RepeatedFailuresTest {
    private final RepeatedFailures failures = new RepeatedFailures();

    @Test
    void theSameFailureIsNewOnlyOnce() {
        assertThat(failures.isNew(failure("first visitor"))).isTrue();
        assertThat(failures.isNew(failure("second visitor"))).isFalse();
        assertThat(failures.isNew(new IllegalArgumentException("elsewhere"))).isTrue();
    }

    private static IllegalStateException failure(String message) {
        return new IllegalStateException(message);
    }
}
