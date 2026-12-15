package gg.modl.backend.update.install;

import gg.modl.update.ArtifactKind;
import gg.modl.update.ReleaseArtifact;
import gg.modl.update.ReleaseTrust;
import gg.modl.update.ReleaseVerificationException;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import gg.modl.update.UpdateFiles;
import gg.modl.update.VerifiedCopy;
import java.io.IOException;
import java.nio.file.Files;

public final class VerifiedArtifacts {
    private VerifiedArtifacts() {
    }

    public static VerifiedCopy copy(UpdateFiles files, String relativeArtifact, ArtifactKind kind, ReleaseTrust trust) throws IOException {
        ReleaseVersion version = files.versionOf(relativeArtifact);
        SignedRelease release;
        try {
            release = trust.verify(Files.readAllBytes(files.envelope(version)));
        } catch (ReleaseVerificationException e) {
            throw new IOException("The release file of modl " + version + " does not verify: " + e.getMessage(), e);
        }
        if (!release.version().equals(version)) {
            throw new IOException("The release file in " + files.versionDirectory(version) + " is for modl " + release.version());
        }
        ReleaseArtifact artifact = release.manifest().artifact(kind)
            .orElseThrow(() -> new IOException("The release file of modl " + version + " lists no " + kind + " artifact"));
        return VerifiedCopy.of(files.resolve(relativeArtifact), artifact, files.runDirectory());
    }
}
