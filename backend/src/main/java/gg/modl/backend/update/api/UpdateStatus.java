package gg.modl.backend.update.api;

import gg.modl.backend.update.check.CheckOutcome;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.InstallState;
import gg.modl.backend.server.connection.KnownServer;
import gg.modl.backend.update.install.UpdateRoute;
import gg.modl.backend.update.rollout.RolloutProgress;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.update.state.FailedUpdate;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.release.SignedRelease;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.List;

public record UpdateStatus(
    ReleaseVersion currentVersion,
    DeploymentProfile deployment,
    @Nullable OfferedUpdate release,
    boolean dismissed,
    boolean checksEnabled,
    boolean checksManagedByConfig,
    boolean includePrereleases,
    boolean automaticPatches,
    boolean automaticPatchesSupported,
    @Nullable Instant lastCheckedAt,
    @Nullable Instant nextCheckAt,
    @Nullable CheckOutcome lastOutcome,
    InstallState install,
    @Nullable FailedUpdate lastFailure,
    int refusedServers,
    boolean preUpdateBackup,
    List<KnownServer> servers,
    @Nullable RolloutProgress rollout
) {
    public record OfferedUpdate(SignedRelease release, String releaseUrl, UpdateEligibility availability, UpdateRoute route,
                                @Nullable String imageReference) {
    }
}
