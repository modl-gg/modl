package gg.modl.backend.server.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.server.connection.KnownServer.Contact;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.update.compat.PluginReports;
import gg.modl.backend.update.compat.RefusedServers;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class KnownServersTest {
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");
    private static final PluginUpdateReport READY = PluginUpdateReport.of(PluginUpdateStatus.READY, ReleaseVersion.parse("3.1.0"));

    private final MutableClock clock = new MutableClock(NOW);
    private final ConnectedServerRegistry registry = mock(ConnectedServerRegistry.class);
    private final LiveNetworkView network = mock(LiveNetworkView.class);
    private final RefusedServers refused = mock(RefusedServers.class);
    private final PluginReports reports = mock(PluginReports.class);
    private final KnownServers servers = new KnownServers(registry, network, refused, reports, clock);

    @BeforeEach
    void withoutReports() {
        when(reports.of(any(), anyString())).thenReturn(Optional.empty());
    }

    @Test
    void aConnectedServerIsListedOnceWithItsReport() {
        when(network.sessions()).thenReturn(List.of(live("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, READY)));
        when(registry.reported()).thenReturn(List.of(reported("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, NOW.minusSeconds(900), false)));

        assertThat(servers.current()).singleElement().satisfies(server -> {
            assertThat(server.contact()).isEqualTo(Contact.HUB);
            assertThat(server.platform()).isEqualTo("VELOCITY");
            assertThat(server.update()).isEqualTo(READY);
            assertThat(server.firstSeen()).isEqualTo(NOW.minusSeconds(900));
        });
    }

    @Test
    void everyServerHasItsOwnIdThatNamesNoKeyAndStaysTheSame() {
        when(network.sessions()).thenReturn(List.of(
            live("lobby-1", "lobby", ServerRole.SERVER_ROLE_MEMBER, null),
            live("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, null),
            live("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, READY)));

        List<String> ids = servers.current().stream().map(KnownServer::id).toList();

        assertThat(ids).hasSize(2).doesNotHaveDuplicates().allMatch(id -> id.matches("[0-9a-f]{64}"));
        clock.advance(Duration.ofMinutes(1));
        assertThat(servers.current()).extracting(KnownServer::id).isEqualTo(ids);
    }

    @Test
    void aRestartingProxyIsStillKnownUntilItComesBack() {
        ConnectedServer stopped = reported("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, NOW.minusSeconds(20), true);
        when(registry.reported()).thenReturn(List.of(stopped));
        assertThat(servers.current()).singleElement().extracting(KnownServer::contact).isEqualTo(Contact.GONE);

        when(refused.current()).thenReturn(List.of(refused("proxy-2", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), NOW)));
        when(refused.stillCalls(refused("proxy-2", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), NOW))).thenReturn(true);

        assertThat(servers.current()).singleElement().satisfies(server -> {
            assertThat(server.contact()).isEqualTo(Contact.REFUSED);
            assertThat(server.connected()).isTrue();
            assertThat(server.name()).isEqualTo("Proxy");
            assertThat(server.pluginVersion()).isEqualTo("3.1.0");
        });
    }

    @Test
    void aRefusedServerThatStoppedCallingIsNotConnected() {
        when(refused.current()).thenReturn(List.of(refused("proxy-1", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), NOW.minusSeconds(200))));

        assertThat(servers.current()).singleElement().extracting(KnownServer::connected).isEqualTo(false);
    }

    @Test
    void aMemberThatCameBackReplacesItsEarlierStartByName() {
        when(registry.reported()).thenReturn(List.of(
            reported("lobby-1", "lobby", ServerRole.SERVER_ROLE_MEMBER, NOW.minusSeconds(30), true)));
        when(refused.current()).thenReturn(List.of(refused("lobby-2", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), NOW)));

        assertThat(servers.current()).singleElement().extracting(KnownServer::pluginVersion).isEqualTo("3.1.0");
    }

    @Test
    void twoConnectedProxiesAreNeverMerged() {
        when(network.sessions()).thenReturn(List.of(live("proxy-1", "", ServerRole.SERVER_ROLE_CORE, null),
            live("proxy-2", "", ServerRole.SERVER_ROLE_CORE, null)));

        assertThat(servers.current()).hasSize(2);
    }

    @Test
    void aProxyThatOnlyPollsIsNeverHiddenByAnotherOneOnTheSameKey() {
        when(network.sessions()).thenReturn(List.of(live("proxy-2", "", ServerRole.SERVER_ROLE_CORE, null)));
        when(registry.reported()).thenReturn(List.of(
            reported("proxy-1", "", ServerRole.SERVER_ROLE_CORE, NOW.minusSeconds(61), false)));
        assertThat(ConnectedServersView.POLLING_WINDOW).isGreaterThan(Duration.ofSeconds(61));

        assertThat(servers.current()).extracting(KnownServer::contact).containsExactlyInAnyOrder(Contact.HUB, Contact.POLLING);
    }

    @Test
    void aServerThatOnlyPollsIsConnectedWhileItCallsAndGivesItsReport() {
        when(reports.of(MinecraftCredential.instanceKey(), "boot-of-proxy-1")).thenReturn(Optional.of(READY));
        when(registry.reported()).thenReturn(List.of(reported("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, NOW, false)));
        assertThat(servers.current()).singleElement().satisfies(server -> {
            assertThat(server.contact()).isEqualTo(Contact.POLLING);
            assertThat(server.update()).isEqualTo(READY);
        });

        clock.advance(ConnectedServersView.POLLING_WINDOW.plus(Duration.ofSeconds(1)));
        assertThat(servers.current()).singleElement().satisfies(server -> {
            assertThat(server.contact()).isEqualTo(Contact.GONE);
            assertThat(server.update()).isNull();
        });
    }

    @Test
    void aPollingServerThatHostsThePanelIsKnownAsTheHostWithTheReportOfItsBoot() {
        ServerIdentity host = new ServerIdentity(MinecraftCredential.internalKey(), "host-boot");
        when(reports.of(MinecraftCredential.internalKey(), "host-boot")).thenReturn(Optional.of(READY));
        when(registry.reported()).thenReturn(List.of(new ConnectedServer("host-instance", host, "Proxy", "VELOCITY", "3.0.0", "", 0,
            NOW, NOW, ServerRole.SERVER_ROLE_CORE, false, false, VersionCompatibility.COMPATIBLE, null)));

        assertThat(servers.current()).singleElement().satisfies(server -> {
            assertThat(server.hostsThePanel()).isTrue();
            assertThat(server.update()).isEqualTo(READY);
        });
    }

    @Test
    void aConnectedServerWithoutAReportOnTheHubUsesTheReportOfItsBoot() {
        when(reports.of(MinecraftCredential.instanceKey(), "boot-of-proxy-1")).thenReturn(Optional.of(READY));
        when(network.sessions()).thenReturn(List.of(live("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, null)));
        when(registry.reported()).thenReturn(List.of(reported("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, NOW, false)));

        assertThat(servers.current()).singleElement().extracting(KnownServer::update).isEqualTo(READY);
    }

    @Test
    void aServerRefusedAfterItsStartupIsListedOnce() {
        when(registry.reported()).thenReturn(List.of(reported("proxy-1", "Proxy", ServerRole.SERVER_ROLE_CORE, NOW, false)));
        when(refused.current()).thenReturn(List.of(new RefusedServer("boot-of-proxy-1", "VELOCITY", "3.1.0",
            VersionCompatibility.SERVER_OLDER, NOW, NOW, ServerRole.SERVER_ROLE_UNSPECIFIED, MinecraftCredential.instanceKey(), null)));

        assertThat(servers.current()).singleElement().extracting(KnownServer::pluginVersion).isEqualTo("3.1.0");
    }

    @Test
    void aMemberKeyNeverHidesTheProxy() {
        when(registry.reported()).thenReturn(List.of(reported("proxy-1", "", ServerRole.SERVER_ROLE_CORE, NOW.minusSeconds(60), true)));
        when(refused.current()).thenReturn(List.of(new RefusedServer("boot-of-proxy-1", "VELOCITY", "3.1.0",
            VersionCompatibility.SERVER_OLDER, NOW, NOW, ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), null)));

        assertThat(servers.current()).extracting(KnownServer::role)
            .containsExactlyInAnyOrder(ServerRole.SERVER_ROLE_CORE, ServerRole.SERVER_ROLE_MEMBER);
    }

    private static MinecraftCredential credentialOf(String name, ServerRole role) {
        return role == ServerRole.SERVER_ROLE_MEMBER ? TestCredentials.member(name) : MinecraftCredential.instanceKey();
    }

    private static LiveNetworkSession live(String instanceId, String name, ServerRole role, @Nullable PluginUpdateReport update) {
        return new LiveNetworkSession(instanceId, name, role, credentialOf(name, role), "3.0.0", 0, NOW.minusSeconds(60), List.of(), null,
            update);
    }

    private static ConnectedServer reported(String instanceId, String name, ServerRole role, Instant lastSeen, boolean leftHub) {
        return new ConnectedServer(instanceId, new ServerIdentity(credentialOf(name, role), "boot-of-" + instanceId), name, "VELOCITY",
            "3.0.0", "", 0, NOW.minusSeconds(900), lastSeen, role, false, leftHub, VersionCompatibility.COMPATIBLE, null);
    }

    private static RefusedServer refused(String instanceId, ServerRole role, MinecraftCredential credential, Instant at) {
        return new RefusedServer("boot-of-" + instanceId, "VELOCITY", "3.1.0", VersionCompatibility.SERVER_OLDER, at, at, role, credential,
            null);
    }
}
