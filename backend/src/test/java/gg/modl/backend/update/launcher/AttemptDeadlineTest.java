package gg.modl.backend.update.launcher;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.update.CommittedUpdate;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdatePhase;
import gg.modl.update.UpdateTransaction;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AttemptDeadlineTest {
    private static final Duration BUDGET = Duration.ofMinutes(15);
    private static final long MINUTE = Duration.ofMinutes(1).toNanos();
    private static final Instant NOW = Instant.parse("2026-06-15T14:00:00Z");

    private final UpdateTransaction attempt = transaction("attempt-a", "3.0.0", "3.0.1");

    @Test
    void aCommittedAttemptDisarmsForTheRestOfTheChildsLife() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);
        CommittedUpdate committed = CommittedUpdate.of(attempt, NOW);

        assertThat(deadline.observe(MINUTE, attempt.inPhase(UpdatePhase.STARTING), null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observe(MINUTE, null, committed)).isEqualTo(AttemptDeadline.Verdict.DISARM);
        assertThat(deadline.armed()).isFalse();

        UpdateTransaction staged = transaction("attempt-b", "3.0.1", "3.0.2");
        assertThat(deadline.observe(BUDGET.toNanos() * 2, staged, committed)).isEqualTo(AttemptDeadline.Verdict.DISARM);
        assertThat(deadline.observeUnreadable(BUDGET.toNanos() * 2)).isEqualTo(AttemptDeadline.Verdict.DISARM);
    }

    @Test
    void aPendingThatTheCommitAlreadyCoversDisarms() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observe(BUDGET.toNanos() * 2, attempt, CommittedUpdate.of(attempt, NOW)))
            .isEqualTo(AttemptDeadline.Verdict.DISARM);
    }

    @Test
    void aPendingWithAnotherIdDisarms() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observe(BUDGET.toNanos() * 2, transaction("attempt-b", "3.0.1", "3.0.2"), null))
            .isEqualTo(AttemptDeadline.Verdict.DISARM);
        assertThat(deadline.armed()).isFalse();
    }

    @Test
    void anUnreadableStateDuringARollbackKeepsWaiting() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observe(BUDGET.toNanos() * 2, attempt.rollingBack(), null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observeUnreadable(MINUTE)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.armed()).isTrue();
    }

    @Test
    void anUnreadableStateWhileBackingUpDoesNotSpendTheBudget() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observe(MINUTE, attempt.inPhase(UpdatePhase.BACKING_UP), null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observeUnreadable(BUDGET.toNanos() * 4)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observe(BUDGET.toNanos() - MINUTE, attempt.inPhase(UpdatePhase.MIGRATING), null))
            .isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observe(MINUTE, attempt.inPhase(UpdatePhase.MIGRATING), null)).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void aStateUnreadableBeforeAnyPhaseStopsAfterTheBudget() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observeUnreadable(BUDGET.toNanos() - MINUTE)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.armed()).isTrue();
        assertThat(deadline.observeUnreadable(MINUTE)).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void unreadableTimeCountsTogetherWithReadableTime() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);
        UpdateTransaction migrating = attempt.inPhase(UpdatePhase.MIGRATING);

        assertThat(deadline.observe(BUDGET.toNanos() / 2, migrating, null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observeUnreadable(BUDGET.toNanos() / 2 - MINUTE)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observeUnreadable(MINUTE)).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void aBriefReadFailureWithinTheBudgetKeepsWaiting() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);
        UpdateTransaction starting = attempt.inPhase(UpdatePhase.STARTING);

        assertThat(deadline.observeUnreadable(MINUTE)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observe(MINUTE, starting, null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.armed()).isTrue();
    }

    @Test
    void theAttemptStillPendingAfterTheBudgetStops() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);
        UpdateTransaction migrating = attempt.inPhase(UpdatePhase.MIGRATING);

        assertThat(deadline.observe(BUDGET.toNanos() - MINUTE, migrating, null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observe(MINUTE, migrating, null)).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void timeSpentBackingUpDoesNotCount() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observe(BUDGET.toNanos() * 4, attempt.inPhase(UpdatePhase.BACKING_UP), null))
            .isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.observe(BUDGET.toNanos() - MINUTE, attempt.inPhase(UpdatePhase.MIGRATING), null))
            .isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
    }

    @Test
    void aRollbackInProgressIsNotStopped() {
        AttemptDeadline deadline = new AttemptDeadline(attempt.id(), BUDGET);

        assertThat(deadline.observe(BUDGET.toNanos() * 2, attempt.rollingBack(), null)).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
    }

    private static UpdateTransaction transaction(String id, String from, String to) {
        return UpdateTransaction.builder(id, TransactionKind.JAR, ReleaseVersion.parse(from), ReleaseVersion.parse(to), NOW).build();
    }
}
