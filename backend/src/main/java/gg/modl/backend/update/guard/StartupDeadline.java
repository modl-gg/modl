package gg.modl.backend.update.guard;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.scheduling.RepeatingTasks;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.state.AttemptClock;
import gg.modl.update.state.Heartbeat;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class StartupDeadline {
    private final OperatorNotice notice;
    private final DeploymentProfile profile;
    private final UpdateFiles files;
    private final Clock clock;
    private final Object lock = new Object();
    private @Nullable ScheduledExecutorService timer;
    private @Nullable Instant attemptStartedAt;
    private boolean reported;

    public StartupDeadline(OperatorNotice notice, DeploymentProfile profile, UpdateFiles files, Clock clock) {
        this.notice = notice;
        this.profile = profile;
        this.files = files;
        this.clock = clock;
    }

    public void begin() {
        synchronized (lock) {
            if (attemptStartedAt == null) {
                attemptStartedAt = clock.instant();
            }
        }
    }

    public void enforce(UpdateTransaction transaction) {
        if (profile.returnsByItself(transaction)) {
            return;
        }
        synchronized (lock) {
            if (timer != null) {
                return;
            }
            ScheduledExecutorService started = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "modl-update-deadline");
                thread.setDaemon(true);
                return thread;
            });
            timer = started;
            RepeatingTasks.withFixedDelay(started, () -> reportIfLate(transaction), 1, 1, TimeUnit.SECONDS);
        }
    }

    @PreDestroy
    public void cancel() {
        synchronized (lock) {
            if (timer != null) {
                timer.shutdownNow();
                timer = null;
            }
        }
    }

    boolean reportIfLate(UpdateTransaction transaction) {
        Instant now = clock.instant();
        Instant started;
        synchronized (lock) {
            started = attemptStartedAt;
            if (reported || started == null || !AttemptClock.SERVER_PROCESS.stalled(started, heartbeat(transaction), now)) {
                return false;
            }
            reported = true;
        }
        notice.publish("modl {} has been starting for more than {} minutes after the update from {}. It keeps running, because"
            + " nothing here can return to the previous version by itself. If it never finishes: {}", transaction.to(),
            Duration.between(started, now).toMinutes(), transaction.from(), UpdateWayBack.describe(transaction, profile, files.pendingFile()));
        cancel();
        return true;
    }

    private @Nullable Heartbeat heartbeat(UpdateTransaction transaction) {
        try {
            UpdateTransaction recorded = files.readPending();
            return recorded != null && recorded.id().equals(transaction.id()) ? recorded.heartbeat() : null;
        } catch (IOException e) {
            return null;
        }
    }
}
