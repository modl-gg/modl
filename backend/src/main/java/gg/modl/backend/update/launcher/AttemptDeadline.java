package gg.modl.backend.update.launcher;

import gg.modl.update.CommittedUpdate;
import gg.modl.update.UpdatePhase;
import gg.modl.update.UpdateTransaction;
import org.jspecify.annotations.Nullable;
import java.time.Duration;

final class AttemptDeadline {
    enum Verdict {
        KEEP_WAITING,
        DISARM,
        STOP
    }

    private final String attemptId;
    private long remainingNanos;
    private boolean armed = true;
    private @Nullable UpdatePhase lastPhase;

    AttemptDeadline(String attemptId, Duration budget) {
        this.attemptId = attemptId;
        this.remainingNanos = budget.toNanos();
    }

    boolean armed() {
        return armed;
    }

    Verdict observe(long elapsedNanos, @Nullable UpdateTransaction pending, @Nullable CommittedUpdate committed) {
        if (!armed) {
            return Verdict.DISARM;
        }
        if (pending == null || !stillAttempting(pending, committed)) {
            armed = false;
            return Verdict.DISARM;
        }
        lastPhase = pending.phase();
        return countDown(elapsedNanos);
    }

    Verdict observeUnreadable(long elapsedNanos) {
        if (!armed) {
            return Verdict.DISARM;
        }
        return countDown(elapsedNanos);
    }

    private Verdict countDown(long elapsedNanos) {
        if (lastPhase != UpdatePhase.BACKING_UP) {
            remainingNanos -= elapsedNanos;
        }
        if (lastPhase == UpdatePhase.ROLLBACK || remainingNanos > 0) {
            return Verdict.KEEP_WAITING;
        }
        return Verdict.STOP;
    }

    private boolean stillAttempting(UpdateTransaction pending, @Nullable CommittedUpdate committed) {
        return attemptId.equals(pending.id()) && (committed == null || !committed.commits(pending));
    }
}
