package gg.modl.backend.update.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.update.DeploymentDetector;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.state.InstanceState;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.backend.update.state.ReleaseChannelState;
import gg.modl.update.ReleaseVersion;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LatestReleaseTest {
    private static final String OFFERED = "3.0.2";

    private final InstanceStateRepository repository = mock(InstanceStateRepository.class);
    private SignedTestRelease signer;

    @BeforeEach
    void offerARelease() throws Exception {
        signer = new SignedTestRelease();
        String envelope = ReleaseEnvelopes.text(signer.envelope(OFFERED));
        when(repository.find()).thenReturn(Optional.of(state(envelope)));
    }

    @Test
    void aPluginAlreadyOnTheOfferedReleaseIsNotTold() {
        LatestRelease latest = latestRelease("3.0.0", DeploymentDetector.DOCKER);

        assertThat(latest.pluginNotice("3.0.2")).isEmpty();
    }

    @Test
    void anOlderPluginIsToldEvenWhenTheBackendIsCurrent() {
        LatestRelease latest = latestRelease("3.0.2", DeploymentDetector.DOCKER);

        assertThat(latest.pluginNotice("3.0.1")).map(PluginReleaseNotice::version).contains(OFFERED);
    }

    @Test
    void anUnreadablePluginVersionIsComparedWithTheBackendVersion() {
        assertThat(latestRelease("3.0.0", DeploymentDetector.DOCKER).pluginNotice("unknown"))
            .map(PluginReleaseNotice::version).contains(OFFERED);
        assertThat(latestRelease("3.0.2", DeploymentDetector.DOCKER).pluginNotice(null)).isEmpty();
    }

    @Test
    void anEmbeddedPanelSendsNoNotice() {
        assertThat(latestRelease("3.0.0", DeploymentDetector.EMBEDDED).pluginNotice("3.0.1")).isEmpty();
    }

    private LatestRelease latestRelease(String backendVersion, String deployment) {
        ReleaseBuild build = ReleaseBuild.of(ReleaseVersion.parse(backendVersion), ReleaseVersion.parse("3.0.0"));
        return new LatestRelease(repository, new ImmediateUnitOfWork(),
            new OfferedRelease(new ReleaseEnvelopes(signer.keys())), build, UpdateProperties.defaults(),
            new DeploymentDetector(deployment));
    }

    private static InstanceState state(String stableEnvelope) {
        return new InstanceState("3.0.0", Instant.EPOCH, true, false, null, null, 0, null,
            new ReleaseChannelState(stableEnvelope, null), ReleaseChannelState.EMPTY, null, null, null);
    }
}
