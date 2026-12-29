package gg.modl.backend.update.install;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ArtifactMismatchException;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.time.Clock;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class UpdateStager {
    private final DeploymentProfile profile;
    private final ReleaseBuild build;
    private final UpdateFiles files;
    private final ReleaseTrust trust;
    private final ArtifactDownloader downloader;
    private final InstallPreflight preflight;
    private final boolean backsUp;
    private final UpdateAudit audit;
    private final Clock clock;

    public UpdateStager(DeploymentProfile profile, ReleaseBuild build, UpdateFiles files, ReleaseTrust trust, ArtifactDownloader downloader,
                        InstallPreflight preflight, boolean backsUp, UpdateAudit audit, Clock clock) {
        this.profile = profile;
        this.build = build;
        this.files = files;
        this.trust = trust;
        this.downloader = downloader;
        this.preflight = preflight;
        this.backsUp = backsUp;
        this.audit = audit;
        this.clock = clock;
    }

    public void requireNoUnfinishedUpdate() throws UnfinishedUpdateException {
        UpdateTransaction pending;
        try {
            pending = files.readPending();
        } catch (UpdateStateException e) {
            throw UnfinishedUpdateException.damaged(files.pendingFile().toString(), e);
        }
        if (pending != null) {
            throw UnfinishedUpdateException.pending(pending.to().toString(), files.pendingFile().toString());
        }
    }

    public UpdateTransaction stage(SignedRelease release, @Nullable String requestedBy, ReleasePreparation preparation, StagingProgress progress)
        throws InstallFailedException, UnfinishedUpdateException {
        TransactionKind kind = profile.updateKind().orElseThrow(() -> new InstallFailedException(InstallProblem.INTERNAL,
            "This installation cannot install updates"));
        ArtifactKind artifactKind = profile.artifactKind().orElseThrow();
        ReleaseArtifact artifact = artifact(release, artifactKind);
        requireNoUnfinishedUpdate();
        preflight.check(files, artifact.size(), backsUp);
        reverify(release);
        download(release, artifact, progress);
        progress.preparing();
        prepare(preparation, release);
        UpdateTransaction staged = staged(kind, artifactKind, release.version());
        requireNoUnfinishedUpdate();
        audit.record(UpdateAudit.startedDescription(build.version(), release.version()), requestedBy);
        try {
            files.writePending(staged);
        } catch (IOException e) {
            throw new InstallFailedException(InstallProblem.PREPARATION, "The update state could not be written: " + e.getMessage(), e);
        }
        return staged;
    }

    void fetch(SignedRelease release) throws InstallFailedException {
        ArtifactKind artifactKind = profile.artifactKind().orElseThrow(() -> new InstallFailedException(InstallProblem.INTERNAL,
            "This installation cannot install updates"));
        ReleaseArtifact artifact = artifact(release, artifactKind);
        preflight.check(files, artifact.size(), false);
        reverify(release);
        download(release, artifact, StagingProgress.SILENT);
    }

    private static ReleaseArtifact artifact(SignedRelease release, ArtifactKind kind) throws InstallFailedException {
        return release.manifest().artifact(kind).orElseThrow(() -> new InstallFailedException(InstallProblem.VERIFICATION,
            "modl " + release.version() + " lists no " + kind + " artifact"));
    }

    private void reverify(SignedRelease release) throws InstallFailedException {
        try {
            SignedRelease verified = trust.verify(release.envelope());
            if (!verified.version().equals(release.version())) {
                throw new InstallFailedException(InstallProblem.VERIFICATION, "The release file no longer describes modl " + release.version());
            }
        } catch (ReleaseVerificationException e) {
            throw new InstallFailedException(InstallProblem.VERIFICATION, e.getMessage(), e);
        } catch (IOException e) {
            throw new InstallFailedException(InstallProblem.VERIFICATION, "The release keys could not be checked: " + e.getMessage(), e);
        }
    }

    private void download(SignedRelease release, ReleaseArtifact artifact, StagingProgress progress) throws InstallFailedException {
        try {
            downloader.download(files, release, artifact, progress::downloaded);
        } catch (ArtifactMismatchException e) {
            throw new InstallFailedException(InstallProblem.VERIFICATION, e.getMessage(), e);
        } catch (IOException e) {
            throw new InstallFailedException(InstallProblem.DOWNLOAD, e.getMessage(), e);
        }
    }

    private static void prepare(ReleasePreparation preparation, SignedRelease release) throws InstallFailedException {
        try {
            preparation.prepare(release);
        } catch (IOException e) {
            throw new InstallFailedException(InstallProblem.PREPARATION, e.getMessage(), e);
        }
    }

    private UpdateTransaction staged(TransactionKind kind, ArtifactKind artifactKind, ReleaseVersion target) {
        return UpdateTransaction.builder(UUID.randomUUID().toString(), kind, build.version(), target, clock.instant())
            .fromArtifact(RunningArtifact.of(profile, build, files).relativePath())
            .toArtifact(files.relativeArtifact(target, artifactKind))
            .build();
    }
}
