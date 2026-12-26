package gg.modl.backend.realtime.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.auth.RealtimeTopicAuthorizer;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeEventCounters;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReconnectAction;
import gg.modl.proto.modl.v1.Topic;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimePanelAuthorizationSweeperTest {
    private static final String LIVE_SESSION = "live-session";
    private static final String ENDED_SESSION = "logged-out-session";

    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
    private final RealtimeTopicAuthorizer authorizer = mock(RealtimeTopicAuthorizer.class);
    private final SessionService sessionService = mock(SessionService.class);
    private final RealtimeSessionOperations sessionOperations = mock(RealtimeSessionOperations.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final RealtimePrincipal staff = RealtimePrincipal.panel(TestServers.server("server", "admin@example.com"),
        "staff@example.com", LIVE_SESSION);
    private final RealtimePanelAuthorizationSweeper sweeper = new RealtimePanelAuthorizationSweeper(properties, registry, authorizer,
        new RealtimeMetrics(meters), sessionService, sessionOperations, new RealtimeCodec(properties, Clock.systemUTC()));

    @BeforeEach
    void onlyOneSessionIsLive() {
        properties.setEnabled(true);
        when(sessionService.activeSessionIds(any(Server.class), any())).thenReturn(Set.of(LIVE_SESSION));
    }

    @Test
    void aTopicThatLostItsPermissionIsRevokedWithoutAdvice() {
        RealtimeConnectionState state = connect("panel", staff);
        state.request(Set.of(Topic.TOPIC_PANEL_TICKETS, Topic.TOPIC_PANEL_AUDIT));
        state.subscribe(Topic.TOPIC_PANEL_TICKETS);
        state.subscribe(Topic.TOPIC_PANEL_AUDIT);
        when(authorizer.canSubscribe(staff, Topic.TOPIC_PANEL_TICKETS)).thenReturn(true);

        sweeper.enforcePanelAuthorization();

        assertThat(state.getSubscriptions()).containsExactly(Topic.TOPIC_PANEL_TICKETS);
        assertThat(refusals()).isEqualTo(1);
        verify(sessionOperations, never()).deliver(any(), any(), any());
    }

    @Test
    void aRequestedTopicThatGainedItsPermissionIsSubscribedAndThePanelIsToldToResyncOnce() throws Exception {
        RealtimeConnectionState state = connect("panel", staff);
        state.request(Set.of(Topic.TOPIC_PANEL_TICKETS, Topic.TOPIC_PANEL_AUDIT));
        when(authorizer.canSubscribe(eq(staff), any())).thenReturn(true);
        when(sessionOperations.deliver(any(), same(state), any())).thenAnswer(call -> {
            assertThat(state.getSubscriptions())
                .containsExactlyInAnyOrder(Topic.TOPIC_PANEL_TICKETS, Topic.TOPIC_PANEL_AUDIT);
            return true;
        });

        sweeper.enforcePanelAuthorization();
        sweeper.enforcePanelAuthorization();

        ArgumentCaptor<BinaryMessage> advice = ArgumentCaptor.forClass(BinaryMessage.class);
        verify(sessionOperations, times(1)).deliver(any(WebSocketSession.class), same(state), advice.capture());
        RealtimeEnvelope envelope = RealtimeEnvelope.parseFrom(advice.getValue().getPayload().duplicate());
        assertThat(envelope.getReconnectAdvice().getAction()).isEqualTo(ReconnectAction.RECONNECT_ACTION_RESYNC);
        assertThat(refusals()).isZero();
    }

    @Test
    void aTopicThatStaysRefusedIsNotCountedAgain() {
        RealtimeConnectionState state = connect("panel", staff);
        state.request(Set.of(Topic.TOPIC_PANEL_AUDIT));

        sweeper.enforcePanelAuthorization();

        assertThat(state.getSubscriptions()).isEmpty();
        assertThat(refusals()).isZero();
        verify(sessionOperations, never()).deliver(any(), any(), any());
    }

    @Test
    void aTopicThePanelNeverRequestedIsNotAdded() {
        RealtimeConnectionState state = connect("panel", staff);
        state.request(Set.of(Topic.TOPIC_PANEL_TICKETS));
        state.subscribe(Topic.TOPIC_PANEL_TICKETS);
        when(authorizer.canSubscribe(eq(staff), any())).thenReturn(true);

        sweeper.enforcePanelAuthorization();

        assertThat(state.getSubscriptions()).containsExactly(Topic.TOPIC_PANEL_TICKETS);
        verify(authorizer, never()).canSubscribe(staff, Topic.TOPIC_PANEL_AUDIT);
    }

    @Test
    void panelConnectionsWhoseSessionEndedAreClosedAfterOneLookupForAllOfThem() {
        RealtimeConnectionState live = connect("live", staff);
        RealtimeConnectionState ended = connect("ended",
            RealtimePrincipal.panel(staff.server(), "staff@example.com", ENDED_SESSION));

        sweeper.enforcePanelAuthorization();

        verify(sessionService, times(1)).activeSessionIds(any(Server.class), eq(Set.of(LIVE_SESSION, ENDED_SESSION)));
        verify(sessionOperations).requestClose(any(WebSocketSession.class), same(ended), any(CloseStatus.class), eq("panel_session_ended"));
        verify(sessionOperations, never()).requestClose(any(), same(live), any(), any());
    }

    @Test
    void leavesMinecraftConnectionsUntouched() {
        RealtimeConnectionState state = connect("minecraft", RealtimePrincipal.minecraft(staff.server(), "instance-1"));
        state.request(Set.of(Topic.TOPIC_MINECRAFT_PUNISHMENTS));
        state.subscribe(Topic.TOPIC_MINECRAFT_PUNISHMENTS);

        sweeper.enforcePanelAuthorization();

        assertThat(state.getSubscriptions()).containsExactly(Topic.TOPIC_MINECRAFT_PUNISHMENTS);
        verifyNoInteractions(authorizer, sessionOperations);
    }

    @Test
    void doesNothingWhenDisabled() {
        properties.setEnabled(false);
        RealtimeConnectionState state = connect("panel-disabled", staff);
        state.request(Set.of(Topic.TOPIC_PANEL_TICKETS));
        state.subscribe(Topic.TOPIC_PANEL_TICKETS);

        sweeper.enforcePanelAuthorization();

        assertThat(state.getSubscriptions()).containsExactly(Topic.TOPIC_PANEL_TICKETS);
        verifyNoInteractions(authorizer, sessionOperations);
    }

    @Test
    void skipsUnauthenticatedConnections() {
        registry.register(RealtimeSockets.open("pending")).request(Set.of(Topic.TOPIC_PANEL_TICKETS));

        sweeper.enforcePanelAuthorization();

        verifyNoInteractions(authorizer, sessionOperations);
    }

    private double refusals() {
        return RealtimeEventCounters.realtimeEventCount(meters, "topic_auth_failure", "phase", "resweep");
    }

    private RealtimeConnectionState connect(String id, RealtimePrincipal principal) {
        RealtimeConnectionState state = registry.register(RealtimeSockets.open(id));
        state.authenticate(principal);
        return state;
    }
}
