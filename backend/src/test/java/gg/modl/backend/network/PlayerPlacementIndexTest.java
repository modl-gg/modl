package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.state.RealtimeOutbox;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.ServerRole;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class PlayerPlacementIndexTest {
    private static final String PLAYER = "1f8fad5b-d9cb-469f-a165-70867728950e";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T12:00:00Z"));
    private final PlayerPlacementIndex placements = new PlayerPlacementIndex(clock);
    private final NetworkSession proxy = core();

    @Test
    void aPlayerWhoMovedIsRememberedOnTheServerTheyLeftForTwoMinutes() {
        apply(event().setReplace(true).setSnapshotComplete(true).addPlacements(placement(PLAYER, "Lobby")));
        assertThat(placements.recentlyOn(PLAYER, "lobby")).isFalse();

        apply(event().addPlacements(placement(PLAYER, "survival")));

        assertThat(placements.serverOf(PLAYER)).contains("survival");
        assertThat(placements.recentlyOn(PLAYER.toUpperCase(Locale.ROOT), "LOBBY")).isTrue();
        assertThat(placements.recentlyOn(PLAYER, "survival")).isFalse();
        clock.advance(NetworkLimits.PLACEMENT_MEMORY.minus(Duration.ofSeconds(1)));
        assertThat(placements.recentlyOn(PLAYER, "lobby")).isTrue();
        clock.advance(Duration.ofSeconds(1));
        assertThat(placements.recentlyOn(PLAYER, "lobby")).isFalse();
    }

    @Test
    void aPlayerWhoLeftTheNetworkIsRememberedOnTheirLastServer() {
        apply(event().setReplace(true).setSnapshotComplete(true).addPlacements(placement(PLAYER, "lobby")));

        apply(event().addLeftUuids(PLAYER));

        assertThat(placements.serverOf(PLAYER)).isEmpty();
        assertThat(placements.recentlyOn(PLAYER, "lobby")).isTrue();
        assertThat(placements.recentlyOn(PLAYER, "survival")).isFalse();
    }

    @Test
    void aRepeatedSnapshotRemembersNobody() {
        apply(event().setReplace(true).setSnapshotComplete(true).addPlacements(placement(PLAYER, "lobby")));

        apply(event().setReplace(true).addPlacements(placement(PLAYER, "lobby")));
        apply(event().setSnapshotComplete(true));

        assertThat(placements.recentlyOn(PLAYER, "lobby")).isFalse();
    }

    @Test
    void onlyTheNewestDeparturesAreRemembered() {
        apply(event().setReplace(true).setSnapshotComplete(true).addPlacements(placement(PLAYER, "lobby")));
        apply(event().addLeftUuids(PLAYER));
        assertThat(placements.recentlyOn(PLAYER, "lobby")).isTrue();

        for (int round = 0; round < NetworkLimits.REMEMBERED_PLACEMENTS / NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION; round++) {
            HostedPlayersEvent.Builder joined = event();
            HostedPlayersEvent.Builder left = event();
            for (int index = 0; index < NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION; index++) {
                String uuid = new UUID(round + 1L, index).toString();
                joined.addPlacements(placement(uuid, "lobby"));
                left.addLeftUuids(uuid);
            }
            apply(joined);
            apply(left);
        }

        assertThat(placements.recentlyOn(PLAYER, "lobby")).isFalse();
        assertThat(placements.recentlyOn(new UUID(1, 0).toString(), "lobby")).isTrue();
    }

    private void apply(HostedPlayersEvent.Builder event) {
        placements.apply(proxy, event.build(), List.of());
    }

    private static HostedPlayersEvent.Builder event() {
        return HostedPlayersEvent.newBuilder();
    }

    private static PlayerPlacement placement(String uuid, String server) {
        return PlayerPlacement.newBuilder().setMinecraftUuid(uuid).setServerName(server).build();
    }

    private NetworkSession core() {
        RealtimePrincipal principal = RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"),
            "proxy-instance", MinecraftCredential.instanceKey(), ServerRole.SERVER_ROLE_CORE, "Proxy", "3.0.0");
        return new NetworkSession(mock(WebSocketSession.class), new RealtimeConnectionState(new RealtimeOutbox(100, 1 << 20), clock),
            principal, clock);
    }
}
