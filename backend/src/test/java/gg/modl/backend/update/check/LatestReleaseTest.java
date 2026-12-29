package gg.modl.backend.update.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.TestReleases;
import gg.modl.update.state.UpdateFiles;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LatestReleaseTest {
    private static final String OFFERED = "3.0.2";

    @TempDir
    Path data;

    private final InstanceStateRepository repository = mock(InstanceStateRepository.class);
    private TestReleases signer;

    @BeforeEach
    void offerARelease() throws Exception {
        signer = TestReleases.create();
        String envelope = ReleaseEnvelopes.text(signer.envelope(TestReleases.manifest(OFFERED)));
        when(repository.find()).thenReturn(Optional.of(state(envelope)));
    }

    @Test
    void aPluginAlreadyOnTheOfferedReleaseIsNotTold() {
        LatestRelease latest = latestRelease("3.0.0", new DeploymentProfile.Docker());

        assertThat(latest.pluginNotice("3.0.2")).isEmpty();
    }

    @Test
    void aVersionThePluginGetsFromThisServerIsNotAnnounced() {
        assertThat(latestRelease("3.0.2", new DeploymentProfile.Docker()).pluginNotice("3.0.1")).isEmpty();
    }

    @Test
    void aReleaseTheServerItselfDoesNotRunYetIsAnnounced() {
        LatestRelease latest = latestRelease("3.0.1", new DeploymentProfile.Docker());

        assertThat(latest.pluginNotice("3.0.0")).contains(new PluginReleaseNotice(OFFERED,
            "https://github.com/modl-gg/modl/releases/tag/v" + OFFERED));
    }

    @Test
    void anUnreadablePluginVersionIsComparedWithTheBackendVersion() {
        assertThat(latestRelease("3.0.0", new DeploymentProfile.Docker()).pluginNotice("unknown"))
            .map(PluginReleaseNotice::version).contains(OFFERED);
        assertThat(latestRelease("3.0.2", new DeploymentProfile.Docker()).pluginNotice(null)).isEmpty();
    }

    @Test
    void anEmbeddedPanelSendsNoNotice() {
        assertThat(latestRelease("3.0.0", embedded()).pluginNotice("3.0.1")).isEmpty();
    }

    private LatestRelease latestRelease(String backendVersion, DeploymentProfile deployment) {
        ReleaseBuild build = ReleaseBuild.of(ReleaseVersion.parse(backendVersion), ReleaseVersion.parse("3.0.0"));
        return new LatestRelease(repository, new ImmediateUnitOfWork(),
            new OfferedRelease(new ReleaseEnvelopes(ReleaseTrust.of(signer.keys(), new UpdateFiles(data)))), build,
            deployment, new PluginTargets(build, event -> {
            }));
    }

    private static DeploymentProfile embedded() {
        return new DeploymentProfile.Embedded(EmbeddedHostContract.Inputs.builder(Map.of(), (level, message) -> {
        }, budget -> {
        }, ReleaseVersion.parse("3.0.0"), List.of()).build());
    }

    private static InstanceState state(String stableEnvelope) {
        return new InstanceState("3.0.0", Instant.EPOCH, true, false, null, null, 0, null,
            new ReleaseChannelState(stableEnvelope, null), ReleaseChannelState.EMPTY, null, null, null, null, 0, false);
    }
}
