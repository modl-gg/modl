package gg.modl.backend.update.rollout;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.server.connection.KnownServers;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.backend.update.check.ReleaseEnvelopes;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.UpdateAudit;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.StoredRollout;
import gg.modl.update.release.SignedRelease;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ServerRollouts implements SmartInitializingSingleton {
    private final CurrentRollout current;
    private final InstanceStateRepository repository;
    private final KnownServers servers;
    private final PanelUpdate panel;
    private final UpdateInstaller installer;
    private final MaintenanceOperations maintenance;
    private final RolloutLease lease;
    private final PluginTargets targets;
    private final UpdateAudit audit;
    private final ScheduledDatabaseJobs jobs;
    private final ReleaseBuild build;
    private final Clock clock;
    private final ReentrantLock lock = new ReentrantLock();

    @Override
    public void afterSingletonsInstantiated() {
        exclusively(current::load);
    }

    @EventListener(InstanceCommittedEvent.class)
    public void onInstanceCommitted() {
        current.committed();
        jobs.run("Loading the update of the Minecraft servers", this::follow);
    }

    @Scheduled(initialDelayString = "PT2S", fixedDelayString = "PT2S")
    public void followWhenRunning() {
        if (current.needsFollowing()) {
            jobs.run("Following the update of the Minecraft servers", this::follow);
        }
    }

    public Optional<RolloutProgress> progress() {
        RolloutState state = current.state();
        ServerRollout rollout = state.rollout();
        boolean panelReady = rollout != null && (rollout.restarting() || panelIsReady(rollout, readiness(rollout.release())));
        return Optional.ofNullable(state.stored()).map(stored -> new RolloutProgress(stored, panelReady));
    }

    public InstallState installState() {
        ServerRollout rollout = current.rollout();
        return rollout == null ? installer.state() : panel.state(rollout);
    }

    public void start(SignedRelease release, @Nullable String requestedBy) {
        exclusively(() -> {
            maintenance.requireNoConflict(MaintenanceKind.UPDATE);
            ServerRollout running = current.rollout();
            if (running != null && running.version().equals(release.version())) {
                return;
            }
            panel.forgetFailures();
            if (running == null && panel.installsItself() && current.isSettled() && readiness(release).knowsNoServer()) {
                panel.installNow(release, requestedBy);
                return;
            }
            Instant startedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            current.change(() -> {
                repository.startRollout(release.version().toString(), ReleaseEnvelopes.text(release.envelope()), startedAt);
                audit.record("Update of this modl server and its Minecraft servers from modl " + build.version() + " to "
                    + release.version() + " started", requestedBy);
            });
        });
    }

    public void installPanelOnly(SignedRelease release, @Nullable String requestedBy) {
        exclusively(() -> {
            panel.installNow(release, requestedBy);
            current.stored().ifPresent(replaced -> current.end(replaced, "Update of the Minecraft servers to modl " + replaced.version()
                + " replaced by modl " + release.version(), requestedBy));
        });
    }

    public void cancel(String requestedBy) {
        exclusively(() -> {
            StoredRollout rollout = current.stored().orElseThrow(ServerRollouts::notRunning);
            if (panel.isInstalling(rollout.version())) {
                throw new ConflictException("modl " + rollout.version() + " is already being installed", UpdateErrors.IN_PROGRESS);
            }
            current.end(rollout, "Cancelled the update of this modl server and its Minecraft servers to modl " + rollout.version(),
                requestedBy);
        });
    }

    public void continueWithoutWaiting(String requestedBy) {
        exclusively(() -> {
            RolloutProgress progress = progress().orElseThrow(ServerRollouts::notRunning);
            ServerRollout rollout = current.rollout();
            if (progress.rollout().continued()) {
                return;
            }
            if (rollout == null || !progress.panelReady()) {
                throw new ConflictException("This modl server is not ready for modl " + progress.rollout().version() + " yet",
                    UpdateErrors.PANEL_NOT_READY);
            }
            String leftOut = ServerNames.of(readiness(rollout.release()).waitingFor());
            lease.take();
            restart(rollout, () -> {
                if (repository.continueRollout(rollout.stored().version(), rollout.startedAt())) {
                    audit.record("Continued the update to modl " + rollout.version()
                        + (leftOut.isEmpty() ? "" : " without waiting for " + leftOut), requestedBy);
                }
            });
        });
    }

    public void retry(String requestedBy) {
        exclusively(() -> {
            panel.forgetFailures();
            current.change(() -> {
                repository.raiseServerUpdateAttempt(clock.instant());
                audit.record("Asked the Minecraft servers to try the update to modl " + targets.current().version() + " again", requestedBy);
            });
        });
    }

    private void follow() {
        exclusively(() -> {
            current.loadWhenOutdated();
            ServerRollout rollout = current.rollout();
            if (rollout == null) {
                return;
            }
            RolloutReadiness readiness = readiness(rollout.release());
            if (rollout.restarting()) {
                lease.tryTake();
                finish(rollout, readiness);
            } else {
                prepare(rollout, readiness);
            }
        });
    }

    private void prepare(ServerRollout rollout, RolloutReadiness readiness) {
        if (panel.installsItself()) {
            panel.prepare(rollout.release());
        }
        if (panelIsReady(rollout, readiness) && current.isSettled() && readiness.everyServerIsPrepared() && lease.tryTake()) {
            restart(rollout, () -> repository.moveRolloutToRestarting(rollout.stored().version(), rollout.startedAt()));
        }
    }

    private void finish(ServerRollout rollout, RolloutReadiness readiness) {
        if (!panel.installsItself()) {
            if (readiness.panelHostFailed()) {
                current.stored().ifPresent(stored -> current.endByItself(stored, RolloutEnd.UPDATE_FAILED));
            }
            return;
        }
        if (readiness.aCoreWaitsForThePanel()
            || (current.isSettled() && (readiness.knowsNoServer() || readiness.onlyMembersAreLeftAndOneWaitsForThePanel()
                || (rollout.continued() && readiness.onlyServersLeftOutHoldThePanel())))) {
            panel.installWhenPossible(rollout.release());
        }
    }

    private void restart(ServerRollout rollout, Runnable write) {
        try {
            current.change(write);
        } catch (RuntimeException e) {
            if (!rollout.restarting()) {
                lease.release();
            }
            throw e;
        }
    }

    private boolean panelIsReady(ServerRollout rollout, RolloutReadiness readiness) {
        return panel.installsItself() ? panel.isPrepared(rollout.version()) : readiness.panelHostIsPrepared();
    }

    private RolloutReadiness readiness(SignedRelease release) {
        return new RolloutReadiness(release.version(), servers.current());
    }

    private static ConflictException notRunning() {
        return new ConflictException("No update of the Minecraft servers is running", UpdateErrors.ROLLOUT_NOT_RUNNING);
    }

    private void exclusively(Runnable action) {
        lock.lock();
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }
}
