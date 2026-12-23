package gg.modl.backend.livemoderation.budget;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LadderStateTest {
    @Test
    void theShareOfTheBudgetPicksTheStep() {
        assertThat(LadderState.of(0.0)).isEqualTo(LadderState.NORMAL);
        assertThat(LadderState.of(0.69)).isEqualTo(LadderState.NORMAL);
        assertThat(LadderState.of(0.7)).isEqualTo(LadderState.SEVERE_ONLY);
        assertThat(LadderState.of(0.9)).isEqualTo(LadderState.REPORTS_ONLY);
        assertThat(LadderState.of(1.0)).isEqualTo(LadderState.PAUSED);
        assertThat(LadderState.of(3.0)).isEqualTo(LadderState.PAUSED);
    }

    @Test
    void eachStepEscalatesLessThanTheOneBefore() {
        assertThat(LadderState.NORMAL.escalates(1)).isTrue();
        assertThat(LadderState.SEVERE_ONLY.escalates(LadderState.SEVERE - 1)).isFalse();
        assertThat(LadderState.SEVERE_ONLY.escalates(LadderState.SEVERE)).isTrue();
        assertThat(LadderState.REPORTS_ONLY.escalates(LadderState.SEVERE)).isFalse();
        assertThat(LadderState.PAUSED.escalates(LadderState.SEVERE)).isFalse();
    }

    @Test
    void onlyThePausedStepStopsTickets() {
        assertThat(LadderState.REPORTS_ONLY.tickets()).isTrue();
        assertThat(LadderState.PAUSED.tickets()).isFalse();
    }
}
