package gg.modl.backend.update.install;

import gg.modl.update.release.SignedRelease;
import org.jspecify.annotations.Nullable;

public record InstallCommand(SignedRelease release, @Nullable String requestedBy) {
}
