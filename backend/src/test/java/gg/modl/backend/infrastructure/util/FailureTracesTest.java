package gg.modl.backend.infrastructure.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class FailureTracesTest {
    @Test
    void theTraceNamesTheCausesAndTheStackButNoMessage() {
        IllegalStateException failure = new IllegalStateException("a chat line", new IOException("a player name"));

        RuntimeException trace = FailureTraces.withoutMessages(failure);

        assertThat(trace).hasMessage("java.lang.IllegalStateException caused by java.io.IOException").hasNoCause();
        assertThat(trace.getStackTrace()).isEqualTo(failure.getStackTrace());
    }
}
