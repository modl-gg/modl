package gg.modl.backend.update.guard;

import gg.modl.backend.infrastructure.startup.AttemptProgress;
import gg.modl.update.state.Heartbeat;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.function.LongConsumer;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class RecordedAttemptProgress implements AttemptProgress {
    private final UpdateFiles files;
    private final LongConsumer host;
    private final Clock clock;

    public RecordedAttemptProgress(UpdateFiles files, LongConsumer host, Clock clock) {
        this.files = files;
        this.host = host;
        this.clock = clock;
    }

    @Override
    public void report(Duration nextReportWithin) {
        long budgetSeconds = Math.max(1, Math.min(Heartbeat.MAX_BUDGET_SECONDS, nextReportWithin.toSeconds()));
        host.accept(budgetSeconds);
        try {
            UpdateTransaction pending = files.readPending();
            if (pending != null) {
                Heartbeat heartbeat = Heartbeat.at(clock.instant(), budgetSeconds);
                files.updatePending(pending.id(), current -> current.withHeartbeat(heartbeat));
            }
        } catch (IOException | RuntimeException e) {
            log.debug("The start progress could not be recorded in {}", files.pendingFile(), e);
        }
    }
}
