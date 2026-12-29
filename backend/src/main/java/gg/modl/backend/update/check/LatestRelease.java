package gg.modl.backend.update.check;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.instance.ProjectLinks;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.release.SignedRelease;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LatestRelease {
    private final InstanceStateRepository repository;
    private final UnitOfWork unitOfWork;
    private final OfferedRelease offered;
    private final ReleaseBuild build;
    private final DeploymentProfile deployment;
    private final PluginTargets targets;

    public Optional<PluginReleaseNotice> pluginNotice(@Nullable String reportedPluginVersion) {
        if (deployment.sharesPluginConsole()) {
            return Optional.empty();
        }
        ReleaseVersion followed = versionToFollow(pluginVersion(reportedPluginVersion));
        return unitOfWork.read(repository::find)
            .flatMap(state -> offered.newerThan(followed, state))
            .map(SignedRelease::version)
            .map(Object::toString)
            .map(version -> new PluginReleaseNotice(version, ProjectLinks.releasePage(version)));
    }

    private ReleaseVersion versionToFollow(ReleaseVersion pluginVersion) {
        ReleaseVersion target = targets.current().version();
        return target.isNewerThan(pluginVersion) ? target : pluginVersion;
    }

    private ReleaseVersion pluginVersion(@Nullable String reported) {
        ReleaseVersion parsed = ReleaseVersion.tryParse(reported);
        return parsed != null ? parsed : build.version();
    }
}
