package gg.modl.backend.update.install;

import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.StartPlan;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.VerifiedCopy;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.file.Files;

public final class VerifiedArtifacts {
    private VerifiedArtifacts() {
    }

    public static VerifiedCopy copy(UpdateFiles files, StartPlan plan, ArtifactKind kind, ReleaseTrust trust) throws IOException {
        String relativeArtifact = plan.artifact();
        if (relativeArtifact == null) {
            throw new IllegalArgumentException("The start plan names no downloaded artifact");
        }
        ReleaseVersion version = files.versionOf(relativeArtifact);
        SignedRelease release = verifiedRelease(files, plan, version, trust);
        if (!release.version().equals(version)) {
            throw new ArtifactMismatchException("The release file in " + files.versionDirectory(version) + " is for modl " + release.version());
        }
        ReleaseArtifact artifact = release.manifest().artifact(kind)
            .orElseThrow(() -> new ArtifactMismatchException("The release file of modl " + version + " lists no " + kind + " artifact"));
        return VerifiedCopy.of(files.resolve(relativeArtifact), artifact, files.runDirectory());
    }

    private static SignedRelease verifiedRelease(UpdateFiles files, StartPlan plan, ReleaseVersion version, ReleaseTrust trust)
        throws IOException {
        byte[] envelope = Files.readAllBytes(files.envelope(version));
        try {
            return plan.runsInstalledVersion() ? trust.verifyInstalled(envelope) : trust.verify(envelope);
        } catch (ReleaseVerificationException e) {
            ArtifactMismatchException mismatch = new ArtifactMismatchException(
                "The release file of modl " + version + " does not verify: " + e.getMessage());
            mismatch.initCause(e);
            throw mismatch;
        }
    }
}
