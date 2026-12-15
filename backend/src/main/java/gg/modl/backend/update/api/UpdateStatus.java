package gg.modl.backend.update.api;

import gg.modl.backend.update.check.CheckOutcome;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.backend.update.install.InstallState;
import gg.modl.update.UpdateEligibility;
import gg.modl.update.FailedUpdate;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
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
    @Nullable Instant lastCheckedAt,
    @Nullable Instant nextCheckAt,
    @Nullable CheckOutcome lastOutcome,
    InstallState install,
    @Nullable FailedUpdate lastFailure,
    List<RefusedServer> refusedServers,
    boolean preUpdateBackup
) {
    public record OfferedUpdate(SignedRelease release, String releaseUrl, UpdateEligibility availability, boolean requiresPluginUpdate,
                                @Nullable String imageReference) {
    }
}
