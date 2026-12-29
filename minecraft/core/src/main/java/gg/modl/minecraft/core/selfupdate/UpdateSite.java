package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.release.ArtifactKind;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

public interface UpdateSite {
    ArtifactKind artifact();

    String requirementsServer();

    Map<String, @Nullable String> installedVersions();

    Path runningJar() throws SelfUpdateException;

    default boolean usesUpdateFolder() {
        return false;
    }

    default Optional<Path> updateFolder() {
        return Optional.empty();
    }

    default boolean reloading() {
        return false;
    }
}
