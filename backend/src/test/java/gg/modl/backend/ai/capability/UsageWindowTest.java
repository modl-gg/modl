package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UsageWindowTest {
    @ParameterizedTest
    @CsvSource({
        "HOUR, 2026-12-01T13:00:00Z, 2026-12-01T13:00:00Z, 2026-12-01T14:00:00Z",
        "HOUR, 2026-12-01T13:59:59.999Z, 2026-12-01T13:00:00Z, 2026-12-01T14:00:00Z",
        "DAY, 2026-12-01T00:00:00Z, 2026-12-01T00:00:00Z, 2026-12-02T00:00:00Z",
        "DAY, 2026-12-01T23:59:59.999Z, 2026-12-01T00:00:00Z, 2026-12-02T00:00:00Z"
    })
    void aWindowStartsOnItsBoundaryAndEndsOnTheNext(UsageWindow window, Instant at, Instant start, Instant end) {
        assertThat(window.startOf(at)).isEqualTo(start);
        assertThat(window.endOf(at)).isEqualTo(end);
    }
}
