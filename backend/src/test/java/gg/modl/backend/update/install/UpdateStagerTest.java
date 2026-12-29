package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.TestReleases;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateStagerTest {
    static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path data;

    private final TestReleases signer = TestReleases.create();
    private final ArtifactDownloader downloader = mock(ArtifactDownloader.class);
    private final List<String> audit = new ArrayList<>();

    @Test
    void stagingRecordsTheUpdateForTheSupervisorAndAuditsIt() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        SignedRelease release = release("3.0.1");

        UpdateTransaction staged = stager(files, TestProfiles.jar("3.0.0", Set.of(signer.keyId())))
            .stage(release, "owner", ReleasePreparation.NONE, StagingProgress.SILENT);

        UpdateTransaction pending = files.readPending();
        assertThat(pending).isEqualTo(staged);
        assertThat(pending.kind()).isEqualTo(TransactionKind.JAR);
        assertThat(pending.phase()).isEqualTo(UpdatePhase.STAGED);
        assertThat(pending.from()).isEqualTo(BUILD.version());
        assertThat(pending.fromArtifact()).isNull();
        assertThat(pending.toArtifact()).isEqualTo(files.relativeArtifact(release.version(), ArtifactKind.SERVER));
        assertThat(audit).containsExactly("owner: Update from modl 3.0.0 to 3.0.1 started");
        verify(downloader).download(any(), any(), any(), any());
    }

    @Test
    void aChildRunningADownloadedVersionRecordsItAsTheWayBack() throws Exception {
        UpdateFiles files = new UpdateFiles(data);

        UpdateTransaction staged = stager(files, TestProfiles.jar("2.9.0", Set.of(signer.keyId())))
            .stage(release("3.0.1"), "owner", ReleasePreparation.NONE, StagingProgress.SILENT);

        assertThat(staged.fromArtifact()).isEqualTo(files.relativeArtifact(BUILD.version(), ArtifactKind.SERVER));
    }

    @Test
    void anUnfinishedUpdateIsNeverReplaced() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        UpdateTransaction earlier = UpdateTransaction.builder("earlier", TransactionKind.JAR, BUILD.version(),
            ReleaseVersion.parse("3.0.1"), CLOCK.instant()).build();
        files.writePending(earlier);

        assertThatThrownBy(() -> stager(files, TestProfiles.jar("3.0.0", Set.of(signer.keyId())))
            .stage(release("3.0.2"), "owner", ReleasePreparation.NONE, StagingProgress.SILENT))
            .isInstanceOfSatisfying(UnfinishedUpdateException.class, e -> assertThat(e.code()).isEqualTo(UpdateErrors.IN_PROGRESS));
        assertThat(files.readPending()).isEqualTo(earlier);
        assertThat(audit).isEmpty();
        verify(downloader, never()).download(any(), any(), any(), any());
    }

    @Test
    void aDamagedUpdateStateHasItsOwnReason() throws Exception {
        UpdateFiles files = new UpdateFiles(data);
        Files.createDirectories(files.root());
        Files.writeString(files.pendingFile(), "{not json", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> stager(files, TestProfiles.jar("3.0.0", Set.of(signer.keyId()))).requireNoUnfinishedUpdate())
            .isInstanceOfSatisfying(UnfinishedUpdateException.class,
                e -> assertThat(e.code()).isEqualTo(UpdateErrors.STATE_DAMAGED));
    }

    @Test
    void anInstallationWithoutAnUpdateHostStagesNothing() throws Exception {
        UpdateFiles files = new UpdateFiles(data);

        assertThatThrownBy(() -> stager(files, new DeploymentProfile.Docker())
            .stage(release("3.0.1"), "owner", ReleasePreparation.NONE, StagingProgress.SILENT))
            .isInstanceOf(InstallFailedException.class);
        assertThat(files.readPending()).isNull();
    }

    @Test
    void aFailedPreparationLeavesNoUpdateBehind() throws Exception {
        UpdateFiles files = new UpdateFiles(data);

        assertThatThrownBy(() -> stager(files, TestProfiles.jar("3.0.0", Set.of(signer.keyId())))
            .stage(release("3.0.1"), "owner", ignored -> {
                throw new IOException("the plugin refused");
            }, StagingProgress.SILENT))
            .isInstanceOfSatisfying(InstallFailedException.class, e -> assertThat(e.problem()).isEqualTo(InstallProblem.PREPARATION));
        assertThat(files.readPending()).isNull();
        assertThat(audit).isEmpty();
    }

    UpdateStager stager(UpdateFiles files, DeploymentProfile profile) {
        InstallPreflight preflight = new InstallPreflight(data.resolve("backups"), () -> 0L, () -> {
        });
        return new UpdateStager(profile, BUILD, files, ReleaseTrust.of(signer.keys(), files), downloader, preflight, true,
            (description, requestedBy) -> audit.add(requestedBy + ": " + description), CLOCK);
    }

    SignedRelease release(String version) throws Exception {
        return SignedRelease.verify(signer.envelope(TestReleases.manifest(version)), signer.keys());
    }
}
