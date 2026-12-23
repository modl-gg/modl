package gg.modl.backend.livemoderation.outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class ReadinessTest {
    @Test
    void theWilsonLowerBoundMatchesTheTextbookValue() {
        assertThat(Readiness.wilsonLowerBound(100, 95)).isCloseTo(0.8882, within(0.0005));
        assertThat(Readiness.wilsonLowerBound(0, 0)).isZero();
        assertThat(Readiness.wilsonLowerBound(10, 0)).isZero();
    }

    @Test
    void fewerThanFiftyDecidedOutcomesAreNeverReadyEvenWhenAllAgreed() {
        assertThat(Readiness.of("1", 49, 49).ready()).isFalse();
    }

    @Test
    void fiftyAgreedOutcomesMeetTheBar() {
        Readiness readiness = Readiness.of("1", 50, 50);

        assertThat(readiness.lowerBound()).isGreaterThanOrEqualTo(Readiness.MIN_LOWER_BOUND);
        assertThat(readiness.ready()).isTrue();
    }

    @Test
    void agreementBelowTheBoundIsNotReadyAtAnyVolume() {
        assertThat(Readiness.of("1", 100, 95).ready()).isFalse();
        assertThat(Readiness.of("1", 1_000, 920).ready()).isTrue();
        assertThat(Readiness.of("1", 1_000, 900).ready()).isFalse();
    }
}
