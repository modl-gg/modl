package gg.modl.backend.update.install;

import gg.modl.update.SignedRelease;
import org.jspecify.annotations.Nullable;

public record InstallCommand(SignedRelease release, @Nullable String requestedBy) {
}
