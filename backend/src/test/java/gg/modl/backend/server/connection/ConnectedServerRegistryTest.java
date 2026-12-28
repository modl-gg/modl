package gg.modl.backend.server.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.support.TestServers;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.support.TestCredentials;
import gg.modl.backend.instance.MinecraftCredential;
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

class ConnectedServerRegistryTest {
    private static final Instant START = Instant.parse("2026-11-21T12:00:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final List<LiveNetworkSession> live = new ArrayList<>();
    private final ConnectedServerRegistry registry = new ConnectedServerRegistry(clock, new LiveNetworkView() {
        @Override
        public List<LiveNetworkSession> sessions() {
            return live;
        }

        @Override
        public Set<String> connectedKeyIds() {
            return Set.of();
        }
    });

    @Test
    void aStartedServerIsListedAndItsSyncsFillInNameAndPlayers() {
        registry.recordStartup("proxy", core("proxy"), startup("3.0.0", "VELOCITY", "4.3.1"));
        clock.advance(Duration.ofSeconds(5));
        registry.recordHeartbeat(core("proxy"), new ServerHeartbeat("proxy", "Network", 3));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.platform()).isEqualTo("VELOCITY");
            assertThat(server.pluginVersion()).isEqualTo("3.0.0");
            assertThat(server.name()).isEqualTo("Network");
            assertThat(server.onlinePlayers()).isEqualTo(3);
            assertThat(server.role()).isEqualTo(ServerRole.SERVER_ROLE_CORE);
            assertThat(server.hubConnected()).isFalse();
            assertThat(server.lastSeen()).isEqualTo(START.plusSeconds(5));
        });
    }

    @Test
    void aServerThatStartsAgainUnderItsIdKeepsItsNameAndPlayers() {
        registry.recordHeartbeat(core("proxy"), new ServerHeartbeat("proxy", "Network", 3));
        clock.advance(Duration.ofSeconds(5));

        registry.recordStartup("proxy", core("proxy"), startup("3.0.1", "VELOCITY", "4.3.1"));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.name()).isEqualTo("Network");
            assertThat(server.onlinePlayers()).isEqualTo(3);
            assertThat(server.platform()).isEqualTo("VELOCITY");
            assertThat(server.pluginVersion()).isEqualTo("3.0.1");
            assertThat(server.lastSeen()).isEqualTo(START.plusSeconds(5));
        });
    }

    @Test
    void aSyncFromAServerStartedBeforeTheBackendStillRegistersIt() {
        registry.recordHeartbeat(core("paper"), new ServerHeartbeat("paper", "Survival", 0));

        assertThat(registry.reported()).extracting(ConnectedServer::name).containsExactly("Survival");
    }

    @Test
    void heartbeatsWithoutAnInstanceIdAreIgnored() {
        registry.recordHeartbeat(core("unknown"), new ServerHeartbeat(null, "Unknown", 1));

        assertThat(registry.reported()).isEmpty();
    }

    @Test
    void serversDisappearTenMinutesAfterTheyWereLastSeen() {
        registry.recordStartup("paper", core("paper"), startup("3.0.0", "SPIGOT", "1.21.11"));
        clock.advance(ConnectedServerRegistry.EXPIRY.minusSeconds(1));
        assertThat(registry.reported()).hasSize(1);

        clock.advance(Duration.ofSeconds(2));

        assertThat(registry.reported()).isEmpty();
    }

    @Test
    void aServerOnTheHubKeepsItsStartupDetailsPastTheExpiry() {
        registry.recordStartup("proxy", core("proxy"), startup("3.0.0", "VELOCITY", "4.3.1"));
        live.add(hubSession("proxy"));
        clock.advance(ConnectedServerRegistry.EXPIRY.plusMinutes(30));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.platform()).isEqualTo("VELOCITY");
            assertThat(server.serverVersion()).isEqualTo("4.3.1");
        });

        live.clear();
        assertThat(registry.reported()).isEmpty();
    }

    @Test
    void aFullRegistryDropsAServerOffTheHubBeforeOneOnIt() {
        registry.recordStartup("on-hub", core("on-hub"), startup("3.0.0", "VELOCITY", "4.3.1"));
        live.add(hubSession("on-hub"));
        for (int index = 1; index < ConnectedServerRegistry.CAPACITY; index++) {
            clock.advance(Duration.ofMillis(1));
            registry.recordStartup("server-" + index, core("server-" + index), startup("3.0.0", "SPIGOT", "1.21.11"));
        }

        clock.advance(Duration.ofMillis(1));
        registry.recordStartup("newcomer", core("newcomer"), startup("3.0.0", "SPIGOT", "1.21.11"));

        assertThat(registry.reported()).hasSize(ConnectedServerRegistry.CAPACITY)
            .extracting(ConnectedServer::instanceId)
            .contains("on-hub", "newcomer")
            .doesNotContain("server-1");
    }

    @Test
    void theRegistryIsCappedByDroppingTheServerSeenLongestAgo() {
        for (int index = 0; index < ConnectedServerRegistry.CAPACITY; index++) {
            registry.recordStartup("server-" + index, core("server-" + index), startup("3.0.0", "SPIGOT", "1.21.11"));
            clock.advance(Duration.ofMillis(1));
        }

        registry.recordStartup("newcomer", core("newcomer"), startup("3.0.0", "SPIGOT", "1.21.11"));

        assertThat(registry.reported()).hasSize(ConnectedServerRegistry.CAPACITY)
            .extracting(ConnectedServer::instanceId)
            .doesNotContain("server-0")
            .contains("newcomer");
    }

    @Test
    void reportedTextIsTrimmedAndBounded() {
        String longName = "x".repeat(500);
        registry.recordStartup("paper", core("paper"), startup(" 3.0.0 ", null, longName));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.pluginVersion()).isEqualTo("3.0.0");
            assertThat(server.platform()).isEmpty();
            assertThat(server.serverVersion()).hasSize(ReportedText.MAX_LENGTH);
        });
    }

    @Test
    void aMemberStartupIsNamedByItsServerKey() {
        registry.recordStartup("lobby-instance", member("lobby", "lobby-instance"), ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11",
            ServerRole.SERVER_ROLE_MEMBER));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.name()).isEqualTo("lobby");
            assertThat(server.keyName()).isEqualTo("lobby");
            assertThat(server.role()).isEqualTo(ServerRole.SERVER_ROLE_MEMBER);
        });
    }

    @Test
    void onlyTheSameServerOnTheHubIsLive() {
        live.add(new LiveNetworkSession("lobby-instance", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 0, START, List.of(),
            null, null));

        assertThat(registry.isLive("lobby-instance", TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_MEMBER)).isTrue();
        assertThat(registry.isLive("other-instance", TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_MEMBER)).isFalse();
        assertThat(registry.isLive("lobby-instance", TestCredentials.member("survival"), ServerRole.SERVER_ROLE_MEMBER)).isFalse();
        assertThat(registry.isLive("lobby-instance", MinecraftCredential.instanceKey(), ServerRole.SERVER_ROLE_MEMBER)).isFalse();
        assertThat(registry.isLive("lobby-instance", TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_CORE)).isFalse();
    }

    @Test
    void aBootThatIsGivenAnotherIdIsListedOnceUnderTheNewOne() {
        ServerIdentity boot = core("proxy");
        registry.recordStartup("first", boot, startup("3.0.0", "VELOCITY", "4.3.1"));
        registry.recordHeartbeat(boot, new ServerHeartbeat("first", "Network", 3));

        registry.recordStartup("second", boot, startup("3.0.0", "VELOCITY", "4.3.1"));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.instanceId()).isEqualTo("second");
            assertThat(server.name()).isEqualTo("Network");
        });
    }

    @Test
    void aStartupKeepsTheBootIdOfTheServer() {
        registry.recordStartup("proxy", core("proxy"), startup("3.0.0", "VELOCITY", "4.3.1"));
        registry.recordHeartbeat(new ServerIdentity(MinecraftCredential.instanceKey(), null), new ServerHeartbeat("proxy", "Network", 1));

        assertThat(registry.reported()).singleElement().extracting(server -> server.identity().bootId()).isEqualTo("boot-of-proxy");
    }

    @Test
    void aMemberKeyNeverTouchesTheEntryOfACoreWithTheSameId() {
        registry.recordStartup("proxy", core("proxy"), startup("3.0.0", "VELOCITY", "4.3.1"));

        registry.recordHeartbeat(member("lobby", "other"), new ServerHeartbeat("proxy", "Taken", 9));
        registry.recordStartup("proxy", member("lobby", "other"),
            ServerStartupReport.of("2.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        registry.onClosed(closed("proxy", TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_MEMBER));

        assertThat(registry.reported()).filteredOn(server -> server.role() == ServerRole.SERVER_ROLE_CORE).singleElement()
            .satisfies(server -> {
                assertThat(server.platform()).isEqualTo("VELOCITY");
                assertThat(server.pluginVersion()).isEqualTo("3.0.0");
                assertThat(server.name()).isEmpty();
                assertThat(server.leftHub()).isFalse();
            });
        assertThat(registry.reported()).hasSize(2);
    }

    @Test
    void aMemberKeyKeepsOneEntryHoweverManyIdsItNames() {
        for (int index = 0; index < 5; index++) {
            registry.onClosed(closed("instance-" + index, TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_MEMBER));
        }

        assertThat(registry.reported()).extracting(ConnectedServer::instanceId).containsExactly("instance-4");
    }

    @Test
    void theLateEndOfAnOldMemberSessionLeavesTheNewStartAlone() {
        ServerStartupReport report = ServerStartupReport.of("3.0.0", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER);
        registry.recordStartup("old", member("lobby", "old"), report);
        live.add(new LiveNetworkSession("old", "lobby", ServerRole.SERVER_ROLE_MEMBER, TestCredentials.member("lobby"), "3.0.0", 0,
            clock.instant(), List.of(), null, null));
        clock.advance(Duration.ofSeconds(5));
        registry.recordStartup("new", member("lobby", "new"),
            ServerStartupReport.of("3.0.1", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        clock.advance(Duration.ofSeconds(5));
        live.clear();
        registry.onClosed(closed("old", TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_MEMBER, START));

        assertThat(registry.reported()).singleElement().satisfies(server -> {
            assertThat(server.instanceId()).isEqualTo("new");
            assertThat(server.platform()).isEqualTo("SPIGOT");
            assertThat(server.pluginVersion()).isEqualTo("3.0.1");
            assertThat(server.leftHub()).isFalse();
        });
    }

    @Test
    void anOldMemberSessionTheRegistryNeverKnewLeavesTheNewStartAlone() {
        clock.advance(Duration.ofSeconds(5));
        registry.recordStartup("new", member("lobby", "new"),
            ServerStartupReport.of("3.0.1", "SPIGOT", "1.21.11", ServerRole.SERVER_ROLE_MEMBER));
        registry.onClosed(closed("old", TestCredentials.member("lobby"), ServerRole.SERVER_ROLE_MEMBER, START));

        assertThat(registry.reported()).extracting(ConnectedServer::instanceId).containsExactly("new");
    }

    @Test
    void theEndOfAHubSessionMarksOnlyItsOwnEntry() {
        registry.recordStartup("proxy", core("proxy"), startup("3.0.0", "VELOCITY", "4.3.1"));

        registry.onClosed(closed("proxy", MinecraftCredential.internalKey(), ServerRole.SERVER_ROLE_CORE));
        assertThat(registry.reported()).extracting(ConnectedServer::leftHub).containsExactly(false, true);

        registry.onClosed(closed("proxy", MinecraftCredential.instanceKey(), ServerRole.SERVER_ROLE_CORE));
        assertThat(registry.reported()).extracting(ConnectedServer::leftHub).containsExactly(true, true);
    }

    @Test
    void reportedTextIsCutBetweenCharacters() {
        registry.recordHeartbeat(core("paper"), new ServerHeartbeat("paper", "\uD83E\uDD80".repeat(200), 0));

        assertThat(registry.reported()).extracting(ConnectedServer::name)
            .containsExactly("\uD83E\uDD80".repeat(ReportedText.MAX_LENGTH));
    }

    private RealtimeConnectionClosedEvent closed(String instanceId, MinecraftCredential credential, ServerRole role) {
        return closed(instanceId, credential, role, clock.instant());
    }

    private static RealtimeConnectionClosedEvent closed(String instanceId, MinecraftCredential credential, ServerRole role,
                                                        Instant connectedAt) {
        RealtimeConnectionState state = mock(RealtimeConnectionState.class);
        when(state.isAuthenticated()).thenReturn(true);
        when(state.getConnectedAt()).thenReturn(connectedAt);
        when(state.getPrincipal()).thenReturn(RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"), instanceId,
            credential, role, null, "3.0.0"));
        return new RealtimeConnectionClosedEvent(state);
    }

    private static LiveNetworkSession hubSession(String instanceId) {
        return new LiveNetworkSession(instanceId, instanceId, ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "3.0.0", 0, START, List.of(), null, null);
    }

    private static ServerStartupReport startup(String pluginVersion, String platform, String serverVersion) {
        return ServerStartupReport.of(pluginVersion, platform, serverVersion, ServerRole.SERVER_ROLE_CORE);
    }

    private static ServerIdentity core(String instanceId) {
        return new ServerIdentity(MinecraftCredential.instanceKey(), "boot-of-" + instanceId);
    }

    private static ServerIdentity member(String name, String instanceId) {
        return new ServerIdentity(TestCredentials.member(name), "boot-of-" + instanceId);
    }
}
