package gg.modl.backend.update.rollout;

import gg.modl.backend.backup.BackupPolicy;
import gg.modl.backend.database.backup.NightlyBackups;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.OfferedRelease;
import gg.modl.backend.update.install.InstallProblem;
import gg.modl.backend.update.install.InstallStage;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.update.install.UpdateInstaller;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.backend.update.install.UpdateRoute;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class AutomaticPatches {
    private static final int HOURS_PER_DAY = 24;

    private final InstanceStateRepository repository;
    private final UnitOfWork unitOfWork;
    private final OfferedRelease offered;
    private final UpdatePlanner planner;
    private final UpdateInstaller installer;
    private final ServerRollouts rollouts;
    private final UpdateFiles files;
    private final BackupPolicy backups;
    private final NightlyBackups nightlyBackups;
    private final ScheduledDatabaseJobs jobs;
    private final ReleaseBuild build;
    private final Clock clock;

    @Scheduled(cron = "0 0 * * * *")
    public void installWhenDue() {
        int hour = clock.instant().atZone(nightlyBackups.zone()).getHour();
        if (planner.installsUpdates() && hour == (backups.hour() + 1) % HOURS_PER_DAY) {
            jobs.run("The automatic update", this::installAvailablePatch);
        }
    }

    private void installAvailablePatch() {
        InstanceState state = unitOfWork.read(repository::find).orElse(null);
        if (state == null || !state.automaticPatches() || state.rollout() != null) {
            return;
        }
        offered.newerThan(build.version(), state, this::isInstallablePatch).ifPresent(this::install);
    }

    private boolean isInstallablePatch(SignedRelease release) {
        return release.version().sameLine(build.version()) && planner.route(release) == UpdateRoute.PANEL && !failedBefore(release.version());
    }

    private boolean failedBefore(ReleaseVersion version) {
        InstallState current = installer.state();
        if (current.stage() == InstallStage.FAILED && version.toString().equals(current.targetVersion())
            && current.problem() != InstallProblem.DOWNLOAD) {
            return true;
        }
        try {
            FailedUpdate failure = files.readLastFailure();
            return failure != null && failure.to().equals(version);
        } catch (UpdateStateException e) {
            log.warn("The automatic update was skipped, because the last update failure could not be read: {}", e.getMessage());
            return true;
        }
    }

    private void install(SignedRelease release) {
        try {
            rollouts.installPanelOnly(release, null);
        } catch (ConflictException e) {
            log.debug("The automatic update to modl {} was skipped: {}", release.version(), e.getMessage());
        }
    }
}
