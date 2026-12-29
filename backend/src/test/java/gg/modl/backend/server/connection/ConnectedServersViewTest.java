package gg.modl.backend.server.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.compat.PluginReports;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.network.LiveNetworkView;
import gg.modl.backend.support.MutableClock;
import gg.modl.proto.modl.v1.ServerRole;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.compat.PluginCompatibilityPolicy;
import gg.modl.backend.update.compat.RefusedServers;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;

class ConnectedServersViewTest {
    private static final Instant START = Instant.parse("2026-11-22T12:00:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final List<LiveNetworkSession> live = new ArrayList<>();
    private final LiveNetworkView view = new LiveNetworkView() {
        @Override
        public List<LiveNetworkSession> sessions() {
            return live;
        }

        @Override
        public Set<String> connectedKeyIds() {
            return Set.of();
        }
    };
    private final ConnectedServerRegistry registry = new ConnectedServerRegistry(clock, view);
    private final RefusedServers refusedServers = mock(RefusedServers.class);
    private final ConnectedServersView servers = new ConnectedServersView(registry, view, refusedServers,
        new PluginCompatibilityPolicy(ReleaseBuild.of(ReleaseVersion.parse("3.0.1"), ReleaseVersion.parse("3.0.0")), refusedServers,
            mock(PluginReports.class), mock(PluginTargets.class), mock(OperatorNotice.class)), clock);

    @Test
    void aHubSessionMergesIntoItsStartupRowAndItsLivenessWins() {
        registry.recordStartup("lobby", member("lobby", "lobby"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        clock.advance(Duration.ofMinutes(9));
        live.add(new LiveNetworkSession("lobby", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.1", 12, START, List.of(), null, null));

        assertThat(servers.connected()).singleElement().satisfies(server -> {
            assertThat(server.platform()).isEqualTo("SPIGOT");
            assertThat(server.hubConnected()).isTrue();
            assertThat(server.onlinePlayers()).isEqualTo(12);
            assertThat(server.pluginVersion()).isEqualTo("3.0.1");
            assertThat(server.lastSeen()).isEqualTo(clock.instant());
            assertThat(server.compatibility()).isEqualTo(VersionCompatibility.COMPATIBLE);
        });
    }

    @Test
    void aServerOnTheHubKeepsItsPlatformAndVersionPastTheRegistryExpiry() {
        registry.recordStartup("proxy", core("proxy"), ServerStartupReport.of("3.0.0", "VELOCITY", "4.3.1", ServerRole.SERVER_ROLE_CORE));
        registry.recordStartup("lobby", member("lobby", "lobby"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        live.add(new LiveNetworkSession("proxy", "proxy", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "3.0.0", 1, START, List.of(), null, null));
        live.add(new LiveNetworkSession("lobby", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 3, START, List.of(), null, null));
        clock.advance(ConnectedServerRegistry.EXPIRY.plusMinutes(30));

        assertThat(servers.connected())
            .extracting(ConnectedServer::instanceId, ConnectedServer::platform, ConnectedServer::serverVersion, ConnectedServer::hubConnected)
            .containsExactly(tuple("proxy", "VELOCITY", "4.3.1", true), tuple("lobby", "SPIGOT", "1.21.11", true));
    }

    @Test
    void aMemberThatRepeatsItsStartupAfterAPanelRestartShowsItsPlatformInOneRow() {
        live.add(new LiveNetworkSession("lobby", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 3, START, List.of(), null, null));
        assertThat(servers.connected()).singleElement().extracting(ConnectedServer::platform).isEqualTo("");

        registry.recordStartup("lobby", member("lobby", "lobby"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));

        assertThat(servers.connected()).singleElement().satisfies(server -> {
            assertThat(server.platform()).isEqualTo("SPIGOT");
            assertThat(server.serverVersion()).isEqualTo("1.21.11");
            assertThat(server.onlinePlayers()).isEqualTo(3);
        });
    }

    @Test
    void aMemberThatLeftTheHubIsNoLongerListed() {
        registry.recordStartup("lobby", member("lobby", "lobby"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        live.add(new LiveNetworkSession("lobby", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 0, START, List.of(), null, null));
        assertThat(servers.connected()).hasSize(1);

        live.clear();

        assertThat(servers.connected()).isEmpty();
    }

    @Test
    void onlyTheBootOfAMemberThatIsOnTheHubIsListed() {
        registry.recordStartup("lobby-1", member("lobby", "lobby-1"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        clock.advance(Duration.ofSeconds(30));
        registry.recordStartup("lobby-2", member("lobby", "lobby-2"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        clock.advance(Duration.ofSeconds(30));
        registry.recordStartup("lobby-3", member("lobby", "lobby-3"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        live.add(new LiveNetworkSession("lobby-3", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 0, START, List.of(), null, null));

        assertThat(servers.connected()).extracting(ConnectedServer::instanceId).containsExactly("lobby-3");
    }

    @Test
    void aMemberThatStartedButIsNotOnTheHubYetIsNotListed() {
        registry.recordStartup("lobby", member("lobby", "lobby"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));

        assertThat(servers.connected()).isEmpty();
    }

    @Test
    void aCoreThatSyncsOverHttpIsListedWhileItKeepsSyncing() {
        registry.recordStartup("paper", core("paper"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_CORE));
        clock.advance(ConnectedServersView.POLLING_WINDOW.minusSeconds(1));
        registry.recordHeartbeat(core("paper"), new ServerHeartbeat("paper", "Survival", 4));
        clock.advance(ConnectedServersView.POLLING_WINDOW.minusSeconds(1));

        assertThat(servers.connected()).singleElement().satisfies(server -> {
            assertThat(server.name()).isEqualTo("Survival");
            assertThat(server.hubConnected()).isFalse();
        });

        clock.advance(Duration.ofSeconds(2));

        assertThat(servers.connected()).isEmpty();
    }

    @Test
    void refusedServersAreListedWithTheirVerdictAndAnOldPluginIsFlagged() {
        registry.recordStartup("old", core("old"), ServerStartupReport.of("2.9.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_CORE));
        when(refusedServers.current()).thenReturn(List.of(new RefusedServers.RefusedServer("boot-1", "VELOCITY", "3.1.0",
            VersionCompatibility.SERVER_OLDER, START, START, ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), null)));

        assertThat(servers.connected()).extracting(ConnectedServer::instanceId, ConnectedServer::compatibility).containsExactly(
            tuple("old", VersionCompatibility.PLUGIN_OLDER), tuple("boot-1", VersionCompatibility.SERVER_OLDER));
        assertThat(servers.modlVersion()).isEqualTo("3.0.1");
    }

    @Test
    void aServerRefusedAfterItsStartupIsListedOnce() {
        registry.recordStartup("proxy", core("proxy"), ServerStartupReport.of("3.0.0", "VELOCITY", "3.4.0", ServerRole.SERVER_ROLE_CORE));
        when(refusedServers.current()).thenReturn(List.of(refused("boot-of-proxy", TestCredentials.member("lobby"))));
        assertThat(servers.connected()).hasSize(2);

        when(refusedServers.current()).thenReturn(List.of(refused("boot-of-proxy", MinecraftCredential.instanceKey())));
        assertThat(servers.connected()).singleElement().extracting(ConnectedServer::instanceId).isEqualTo("proxy");
    }

    private static RefusedServers.RefusedServer refused(String bootId, MinecraftCredential credential) {
        return new RefusedServers.RefusedServer(bootId, "VELOCITY", "3.1.0", VersionCompatibility.SERVER_OLDER, START, START,
            ServerRole.SERVER_ROLE_CORE, credential, null);
    }

    @Test
    void aConnectedCoreShowsItsLivePlayerCountRatherThanItsLastSync() {
        registry.recordStartup("proxy", core("proxy"), ServerStartupReport.of("3.0.0", "VELOCITY", "3.4.0", ServerRole.SERVER_ROLE_CORE));
        registry.recordHeartbeat(core("proxy"), new ServerHeartbeat("proxy", "Network", 0));
        live.add(new LiveNetworkSession("proxy", "Network", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "3.0.0", 3, START, List.of(), null, null));

        assertThat(servers.connected()).singleElement().satisfies(server -> {
            assertThat(server.onlinePlayers()).isEqualTo(3);
            assertThat(server.hubConnected()).isTrue();
        });
    }

    @Test
    void aCoreWithoutAHubSessionKeepsItsSyncedPlayerCount() {
        registry.recordStartup("proxy", core("proxy"), ServerStartupReport.of("3.0.0", "VELOCITY", "3.4.0", ServerRole.SERVER_ROLE_CORE));
        registry.recordHeartbeat(core("proxy"), new ServerHeartbeat("proxy", "Network", 40));

        assertThat(servers.connected()).singleElement().satisfies(server -> {
            assertThat(server.onlinePlayers()).isEqualTo(40);
            assertThat(server.hubConnected()).isFalse();
        });
    }

    @Test
    void theHomepageCountFollowsTheCoreAndNotItsMembers() {
        registry.recordStartup("proxy", core("proxy"), ServerStartupReport.of("3.0.0", "VELOCITY", "3.4.0", ServerRole.SERVER_ROLE_CORE));
        registry.recordHeartbeat(core("proxy"), new ServerHeartbeat("proxy", "Network", 0));
        live.add(new LiveNetworkSession("proxy", "Network", ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "3.0.0", 3, START, List.of(), null, null));
        live.add(new LiveNetworkSession("survival", "survival", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("survival"), "3.0.0", 2, START, List.of(),
            null, null));
        live.add(new LiveNetworkSession("lobby", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 1, START, List.of(), null, null));

        assertThat(new OnlinePlayerCount(servers, clock).total()).isEqualTo(3);
    }

    private static ServerIdentity core(String instanceId) {
        return new ServerIdentity(MinecraftCredential.instanceKey(), "boot-of-" + instanceId);
    }

    private static ServerIdentity member(String name, String instanceId) {
        return new ServerIdentity(TestCredentials.member(name), "boot-of-" + instanceId);
    }
}
