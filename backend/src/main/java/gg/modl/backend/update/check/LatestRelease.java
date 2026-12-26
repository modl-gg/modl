package gg.modl.backend.update.check;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.instance.ProjectLinks;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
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

    public Optional<PluginReleaseNotice> pluginNotice(@Nullable String reportedPluginVersion) {
        if (deployment.sharesPluginConsole()) {
            return Optional.empty();
        }
        ReleaseVersion pluginVersion = pluginVersion(reportedPluginVersion);
        return unitOfWork.read(repository::find)
            .flatMap(state -> offered.newerThan(pluginVersion, state))
            .map(SignedRelease::version)
            .map(Object::toString)
            .map(version -> new PluginReleaseNotice(version, ProjectLinks.releasePage(version)));
    }

    private ReleaseVersion pluginVersion(@Nullable String reported) {
        ReleaseVersion parsed = ReleaseVersion.tryParse(reported);
        return parsed != null ? parsed : build.version();
    }
}
