package gg.modl.backend.update.launcher;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.update.state.AttemptClock;
import gg.modl.update.state.CommittedUpdate;
import gg.modl.update.state.Heartbeat;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AttemptDeadlineTest {
    private static final Instant START = Instant.parse("2026-06-15T14:00:00Z");
    private static final Duration BUDGET = Duration.ofSeconds(AttemptClock.SERVER_PROCESS_IDLE_SECONDS);

    @TempDir
    Path data;

    private final MovableClock clock = new MovableClock(START);
    private final UpdateTransaction attempt = UpdateTransaction.builder("attempt-a", TransactionKind.JAR, ReleaseVersion.parse("3.0.0"),
        ReleaseVersion.parse("3.0.1"), START).toArtifact("versions/3.0.1/modl-server-3.0.1.jar").build().nextAttempt();
    private UpdateFiles files;
    private AttemptDeadline deadline;

    @BeforeEach
    void stageTheAttempt() throws Exception {
        files = new UpdateFiles(data);
        files.writePending(attempt);
        deadline = new AttemptDeadline(files, attempt.id(), START, clock);
    }

    @Test
    void anAttemptWithoutHeartbeatsStopsAfterTheStartBudget() {
        clock.set(START.plus(BUDGET).minusSeconds(1));
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);

        clock.set(START.plus(BUDGET).plusSeconds(1));
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void aHeartbeatGrantsItsBudgetFromTheMomentItWasTaken() throws Exception {
        Instant backingUp = START.plus(Duration.ofMinutes(10));
        files.writePending(attempt.backingUp().withHeartbeat(Heartbeat.at(backingUp, Heartbeat.MAX_BUDGET_SECONDS)));

        clock.set(backingUp.plusSeconds(Heartbeat.MAX_BUDGET_SECONDS - 1));
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        clock.set(backingUp.plusSeconds(Heartbeat.MAX_BUDGET_SECONDS + 1));
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void aHeartbeatFromAnEarlierAttemptDoesNotExtendThisOne() throws Exception {
        files.writePending(attempt.withHeartbeat(Heartbeat.at(START.minusSeconds(1), Heartbeat.MAX_BUDGET_SECONDS)));

        clock.set(START.plus(BUDGET).plusSeconds(1));

        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void anUnreadableStateKeepsTheLastHeartbeatSeen() throws Exception {
        Instant beat = START.plus(Duration.ofMinutes(5));
        files.writePending(attempt.withHeartbeat(Heartbeat.at(beat, 1800)));
        clock.set(beat);
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);

        Files.writeString(files.pendingFile(), "{", StandardCharsets.UTF_8);
        clock.set(beat.plusSeconds(1799));
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.KEEP_WAITING);
        assertThat(deadline.armed()).isTrue();
        clock.set(beat.plusSeconds(1801));
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.STOP);
    }

    @Test
    void aCommittedAttemptDisarmsForTheRestOfTheChildsLife() throws Exception {
        files.writeCommitted(CommittedUpdate.of(attempt, START));
        files.deletePending();

        clock.set(START.plus(BUDGET.multipliedBy(4)));

        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.DISARM);
        assertThat(deadline.armed()).isFalse();
        files.writePending(attempt);
        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.DISARM);
    }

    @Test
    void aPendingThatTheCommitAlreadyCoversDisarms() throws Exception {
        files.writeCommitted(CommittedUpdate.of(attempt, START));

        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.DISARM);
    }

    @Test
    void aPendingWithAnotherIdDisarms() throws Exception {
        files.writePending(UpdateTransaction.builder("attempt-b", TransactionKind.JAR, ReleaseVersion.parse("3.0.1"),
            ReleaseVersion.parse("3.0.2"), START).build());
        clock.set(START.plus(BUDGET.multipliedBy(2)));

        assertThat(deadline.check()).isEqualTo(AttemptDeadline.Verdict.DISARM);
    }

    static final class MovableClock extends Clock {
        private volatile Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
