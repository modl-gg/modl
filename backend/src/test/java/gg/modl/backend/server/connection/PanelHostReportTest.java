package gg.modl.backend.server.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.compat.PluginCompatibilityPolicy;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.update.compat.PluginCaller;
import gg.modl.backend.update.compat.PluginIdentity;
import gg.modl.backend.update.compat.PluginReports;
import gg.modl.backend.update.compat.RefusedServers;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.version.ReleaseVersion;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class PanelHostReportTest {
    private static final String BOOT_ID = "0a7f3c52-1111-4222-8333-444455556666";
    private static final String INSTANCE_ID = "8f14e45f-ceea-467f-a8b1-3c5d2e7f9a10";
    private static final PluginUpdateReport READY = PluginUpdateReport.of(PluginUpdateStatus.READY, ReleaseVersion.parse("3.1.0"));

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-20T10:00:00Z"));
    private final LiveNetworkView network = mock(LiveNetworkView.class);
    private final ConnectedServerRegistry registry = new ConnectedServerRegistry(clock, network);
    private final PluginReports reports = new PluginReports(clock);
    private final RefusedServers refused = new RefusedServers(clock);
    private final KnownServers servers = new KnownServers(registry, network, refused, reports, clock);
    private final PluginCompatibilityPolicy policy = new PluginCompatibilityPolicy(
        ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0")), refused, reports, mock(PluginTargets.class),
        mock(OperatorNotice.class));

    @Test
    void anEmbeddedHostWithoutAHubLinkIsKnownWithTheReportItSendsOverHttp() {
        MockHttpServletRequest request = request(MinecraftCredential.internalKey());
        registry.recordStartup(INSTANCE_ID, ServerIdentity.of(request),
            ServerStartupReport.of("3.0.0", "VELOCITY", "4.3.1", ServerRole.SERVER_ROLE_CORE));
        report(request);
        registry.recordHeartbeat(ServerIdentity.of(request), new ServerHeartbeat(INSTANCE_ID, "Network", 3));

        assertThat(servers.current()).singleElement().satisfies(server -> {
            assertThat(server.hostsThePanel()).isTrue();
            assertThat(server.contact()).isEqualTo(KnownServer.Contact.POLLING);
            assertThat(server.update()).isEqualTo(READY);
        });
    }

    @Test
    void aReportCountsOnlyForTheKeyThatSentIt() {
        registry.recordStartup(INSTANCE_ID, ServerIdentity.of(request(MinecraftCredential.internalKey())),
            ServerStartupReport.of("3.0.0", "VELOCITY", "4.3.1", ServerRole.SERVER_ROLE_CORE));
        report(request(MinecraftCredential.instanceKey()));
        report(request(TestCredentials.member("lobby")));

        assertThat(servers.current()).singleElement().extracting(KnownServer::update).isNull();
    }

    private void report(MockHttpServletRequest request) {
        policy.requireCompatible(PluginCaller.requesting(PluginIdentity.of("3.0.0", BOOT_ID, "VELOCITY"), request));
    }

    private static MockHttpServletRequest request(MinecraftCredential credential) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestAttribute.MINECRAFT_CREDENTIAL, credential);
        request.addHeader("X-Modl-Plugin-Version", "3.0.0");
        request.addHeader("X-Modl-Boot-Id", BOOT_ID);
        request.addHeader("X-Modl-Platform", "VELOCITY");
        request.addHeader("X-Modl-Plugin-Update", "status=READY;version=3.1.0");
        return request;
    }
}
