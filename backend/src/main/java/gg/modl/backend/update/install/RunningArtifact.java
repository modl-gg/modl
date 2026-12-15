package gg.modl.backend.update.install;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.ArtifactKind;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.UpdateFiles;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record RunningArtifact(@Nullable String relativePath) {
    public static RunningArtifact of(DeploymentProfile profile, ReleaseBuild build, UpdateFiles files) {
        Optional<ReleaseVersion> host = profile.hostVersion();
        Optional<ArtifactKind> kind = profile.artifactKind();
        if (host.isEmpty() || kind.isEmpty() || host.get().equals(build.version())) {
            return new RunningArtifact(null);
        }
        return new RunningArtifact(files.relativeArtifact(build.version(), kind.get()));
    }

    public Optional<String> path() {
        return Optional.ofNullable(relativePath);
    }

    public boolean runs(@Nullable String artifact) {
        return relativePath == null ? artifact == null : relativePath.equals(artifact);
    }
}
