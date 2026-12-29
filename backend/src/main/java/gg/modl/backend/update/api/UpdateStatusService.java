package gg.modl.backend.update.api;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.ProjectLinks;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.connection.KnownServers;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.api.UpdateStatus.OfferedUpdate;
import gg.modl.backend.update.check.CheckOutcome;
import gg.modl.backend.update.check.CheckPolicy;
import gg.modl.backend.update.check.DockerCommands;
import gg.modl.backend.update.check.OfferedRelease;
import gg.modl.backend.update.check.ReleaseChecker;
import gg.modl.backend.update.compat.RefusedServers;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.backend.update.rollout.ServerRollouts;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class UpdateStatusService {
    private final InstanceStateRepository repository;
    private final UnitOfWork unitOfWork;
    private final ReleaseChecker checker;
    private final CheckPolicy policy;
    private final OfferedRelease offered;
    private final ServerRollouts rollouts;
    private final KnownServers servers;
    private final UpdateFiles files;
    private final UpdateProperties properties;
    private final DeploymentProfile deployment;
    private final UpdatePlanner planner;
    private final ReleaseBuild build;
    private final InstanceContext instance;
    private final RefusedServers refusedServers;
    private final PanelActionAuditor auditor;

    public UpdateStatus status() {
        InstanceState state = currentState();
        Optional<SignedRelease> release = offered.newerThan(build.version(), state);
        boolean dismissed = release.isPresent() && state.dismissed(release.get().version().toString(), ownerEmail());
        return new UpdateStatus(
            build.version(),
            deployment,
            release.map(this::describe).orElse(null),
            dismissed,
            policy.effectiveChecksEnabled(state) && policy.checksAvailable(),
            policy.settingsManagedByConfig() || !policy.checksAvailable(),
            state.includePrereleases(),
            state.automaticPatches(),
            planner.installsUpdates(),
            state.lastCheckAt(),
            policy.automaticChecks(state) ? state.nextCheckAt() : null,
            state.lastCheckOutcome() == null ? null : CheckOutcome.fromStored(state.lastCheckOutcome()),
            rollouts.installState(),
            lastFailure(),
            refusedServers.current().size(),
            properties.backsUpBeforeUpdating(),
            servers.current(),
            rollouts.progress().orElse(null));
    }

    public UpdateStatus checkNow() {
        checker.checkNow();
        return status();
    }

    public UpdateStatus dismiss(String version, String email) {
        requireOffered(version);
        unitOfWork.write(() -> repository.dismiss(version, email));
        return status();
    }

    public UpdateStatus saveSettings(boolean checksEnabled, boolean includePrereleases, boolean automaticPatches, String email) {
        boolean checksFixed = policy.settingsManagedByConfig() || !policy.checksAvailable();
        unitOfWork.write(() -> {
            InstanceState before = repository.find().orElseThrow(UpdateStatusService::missingState);
            boolean storedChecks = checksFixed ? before.checksEnabled() : checksEnabled;
            boolean storedPatches = planner.installsUpdates() ? automaticPatches : before.automaticPatches();
            if (storedChecks == before.checksEnabled() && includePrereleases == before.includePrereleases()
                && storedPatches == before.automaticPatches()) {
                return;
            }
            repository.updateSettings(storedChecks, includePrereleases, storedPatches);
            auditor.recordStaffAction(instance.instance(), email, "Changed update settings: automatic checks "
                + onOff(before.checksEnabled()) + " to " + onOff(storedChecks) + ", pre-releases "
                + onOff(before.includePrereleases()) + " to " + onOff(includePrereleases) + ", automatic patch releases "
                + onOff(before.automaticPatches()) + " to " + onOff(storedPatches));
        });
        return status();
    }

    public UpdateStatus install(String version, String email) {
        SignedRelease release = requireOffered(version);
        switch (planner.route(release)) {
            case PANEL -> rollouts.installPanelOnly(release, email);
            case WITH_SERVERS -> rollouts.start(release, email);
            case NOT_HERE -> throw new ConflictException("modl " + version + " cannot be installed from the panel here. "
                + planner.howToUpdate(release), UpdateErrors.NOT_INSTALLABLE);
        }
        return status();
    }

    public UpdateStatus cancelRollout(String email) {
        rollouts.cancel(email);
        return status();
    }

    public UpdateStatus continueRollout(String email) {
        rollouts.continueWithoutWaiting(email);
        return status();
    }

    public UpdateStatus retryServers(String email) {
        rollouts.retry(email);
        return status();
    }

    private SignedRelease requireOffered(String version) {
        return offered.newerThan(build.version(), currentState())
            .filter(release -> release.version().toString().equals(version))
            .orElseThrow(() -> new ConflictException("modl " + version + " is not the release this server offers", UpdateErrors.VERSION_STALE));
    }

    private OfferedUpdate describe(SignedRelease release) {
        ReleaseVersion version = release.version();
        return new OfferedUpdate(release, ProjectLinks.releasePage(version.toString()), planner.installability(release),
            planner.route(release), DockerCommands.imageReference(release).orElse(null));
    }

    private InstanceState currentState() {
        return unitOfWork.read(repository::find).orElseThrow(UpdateStatusService::missingState);
    }

    private static IllegalStateException missingState() {
        return new IllegalStateException("The instance state row is missing");
    }

    @Nullable
    private String ownerEmail() {
        Server server = instance.instance();
        return server.getAdminEmail();
    }

    @Nullable
    private FailedUpdate lastFailure() {
        try {
            return files.readLastFailure();
        } catch (UpdateStateException e) {
            log.warn("Could not read the last update failure: {}", e.getMessage());
            return null;
        }
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }
}
