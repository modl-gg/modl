package gg.modl.backend.update.check;

import gg.modl.update.release.SignedRelease;
import java.util.Optional;

public final class DockerCommands {
    public static final String PULL_AND_RESTART = "docker compose pull && docker compose up -d";

    private DockerCommands() {
    }

    public static Optional<String> imageReference(SignedRelease release) {
        return Optional.ofNullable(release.manifest().imageDigest()).map(digest -> release.version() + "@" + digest);
    }

    public static String howToUpdate(SignedRelease release) {
        return "Set MODL_IMAGE_TAG=" + imageReference(release).orElseGet(() -> release.version().toString()) + " in .env, then run: "
            + PULL_AND_RESTART;
    }
}
