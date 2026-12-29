package gg.modl.backend.update.install;

import gg.modl.update.release.SignedRelease;
import java.util.concurrent.CompletableFuture;

public interface UpdateInstaller {
    InstallState state();

    void install(InstallCommand command);

    CompletableFuture<Void> prepare(SignedRelease release);
}
