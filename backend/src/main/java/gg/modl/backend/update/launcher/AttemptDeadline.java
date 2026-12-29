package gg.modl.backend.update.launcher;

import gg.modl.update.state.AttemptClock;
import gg.modl.update.state.Heartbeat;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateState;
import gg.modl.update.state.UpdateTransaction;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

final class AttemptDeadline {
    enum Verdict {
        KEEP_WAITING,
        DISARM,
        STOP
    }

    private final UpdateFiles files;
    private final String attemptId;
    private final Instant attemptStartedAt;
    private final Clock clock;
    private @Nullable Heartbeat latest;
    private boolean armed = true;

    AttemptDeadline(UpdateFiles files, String attemptId, Instant attemptStartedAt, Clock clock) {
        this.files = files;
        this.attemptId = attemptId;
        this.attemptStartedAt = attemptStartedAt;
        this.clock = clock;
    }

    boolean armed() {
        return armed;
    }

    Verdict check() {
        if (!armed) {
            return Verdict.DISARM;
        }
        try {
            UpdateState state = files.readState();
            UpdateTransaction pending = state.pending();
            if (pending == null || !attemptId.equals(pending.id()) || state.pendingAlreadyCommitted()) {
                armed = false;
                return Verdict.DISARM;
            }
            latest = pending.heartbeat();
        } catch (IOException unreadable) {
            return verdict();
        }
        return verdict();
    }

    private Verdict verdict() {
        return AttemptClock.SERVER_PROCESS.stalled(attemptStartedAt, latest, clock.instant()) ? Verdict.STOP : Verdict.KEEP_WAITING;
    }
}
