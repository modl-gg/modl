package gg.modl.backend.update.rollout;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.InstallCommand;
import gg.modl.backend.update.install.InstallFailedException;
import gg.modl.backend.update.install.InstallProblem;
import gg.modl.backend.update.install.InstallStage;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.version.ReleaseVersion;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class PanelUpdate {
    static final Duration RETRY_AFTER_FAILURE = Duration.ofMinutes(5);
    static final Duration RETRY_AFTER_CONFLICT = Duration.ofSeconds(30);

    private final UpdateInstaller installer;
    private final DeploymentProfile deployment;
    private final Clock clock;
    private @Nullable Preparation preparation;
    private Instant installsFrom = Instant.EPOCH;
    private boolean installing;

    boolean installsItself() {
        return deployment.updateKind().filter(kind -> kind == TransactionKind.JAR).isPresent();
    }

    synchronized void prepare(SignedRelease release) {
        Preparation current = preparation;
        if (current == null || !current.version().equals(release.version()) || current.failedBefore(clock.instant())) {
            preparation = new Preparation(release.version(), installer.prepare(release), clock.instant());
        }
    }

    synchronized boolean isPrepared(ReleaseVersion version) {
        return preparation != null && preparation.version().equals(version) && preparation.succeeded();
    }

    void installNow(SignedRelease release, @Nullable String requestedBy) {
        installer.install(new InstallCommand(release, requestedBy));
    }

    synchronized void installWhenPossible(SignedRelease release) {
        Instant now = clock.instant();
        if (installing && installer.state().stage() == InstallStage.FAILED) {
            installing = false;
            installsFrom = now.plus(RETRY_AFTER_FAILURE);
        }
        if (now.isBefore(installsFrom) || installer.state().busy()) {
            return;
        }
        try {
            installNow(release, null);
            installing = true;
        } catch (ConflictException e) {
            log.debug("The update to modl {} waits: {}", release.version(), e.getMessage());
            installsFrom = now.plus(RETRY_AFTER_CONFLICT);
        }
    }

    synchronized void forgetFailures() {
        installing = false;
        installsFrom = Instant.EPOCH;
        if (preparation != null && preparation.problem() != null) {
            preparation = null;
        }
    }

    boolean isInstalling(String version) {
        InstallState state = installer.state();
        return state.busy() && version.equals(state.targetVersion());
    }

    synchronized InstallState state(ServerRollout rollout) {
        InstallState state = installer.state();
        InstallProblem problem = preparation != null && preparation.version().equals(rollout.version()) ? preparation.problem() : null;
        return state.busy() || problem == null ? state
            : new InstallState(InstallStage.FAILED, rollout.version().toString(), problem, 0);
    }

    private record Preparation(ReleaseVersion version, CompletableFuture<Void> result, Instant startedAt) {
        boolean succeeded() {
            return result.isDone() && !result.isCompletedExceptionally();
        }

        boolean failedBefore(Instant now) {
            return result.isCompletedExceptionally() && !now.isBefore(startedAt.plus(RETRY_AFTER_FAILURE));
        }

        @Nullable InstallProblem problem() {
            if (!result.isCompletedExceptionally()) {
                return null;
            }
            return result.exceptionNow() instanceof InstallFailedException failed ? failed.problem() : InstallProblem.INTERNAL;
        }
    }
}
