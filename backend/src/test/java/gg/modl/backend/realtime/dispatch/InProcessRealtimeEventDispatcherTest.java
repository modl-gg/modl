package gg.modl.backend.realtime.dispatch;

import gg.modl.backend.support.TestServers;
import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.mockito.ArgumentMatchers.any;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionCleanup;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeMessageRateLimiter;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeOutboundExecutor;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.PanelInvalidatedEvent;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PermissionInvalidatedEvent;
import gg.modl.proto.modl.v1.Topic;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class InProcessRealtimeEventDispatcherTest {

    @Test
    void publishesOnlyToAuthenticatedSessionsOnMatchingServerAndTopic() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeCodec codec = new RealtimeCodec(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            codec,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            inlineExecutor()
        );

        WebSocketSession matchingSession = openSession("matching");
        registry.register(matchingSession).authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(matchingSession);
        registry.get(matchingSession).orElseThrow().subscribe(Topic.TOPIC_PANEL_TICKETS);

        WebSocketSession wrongTopicSession = openSession("wrong-topic");
        registry.register(wrongTopicSession).authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(wrongTopicSession);

        WebSocketSession wrongServerSession = openSession("wrong-server");
        registry.register(wrongServerSession).authenticate(RealtimePrincipal.panel(server("server-b"), "staff@example.com", "session-id"));
        registry.onAuthenticated(wrongServerSession);
        registry.get(wrongServerSession).orElseThrow().subscribe(Topic.TOPIC_PANEL_TICKETS);

        RealtimeEnvelope envelope = ticketInvalidated();

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, envelope));

        verify(matchingSession).sendMessage(any(BinaryMessage.class));
        verify(wrongTopicSession, never()).sendMessage(any(BinaryMessage.class));
        verify(wrongServerSession, never()).sendMessage(any(BinaryMessage.class));
    }

    @Test
    void failedSendIsReportedAndSessionIsTerminallyCleanedUp() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeCodec codec = new RealtimeCodec(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            codec,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            inlineExecutor()
        );
        WebSocketSession session = openSession("slow-client");
        when(session.isOpen()).thenReturn(true, true, true, false);
        doThrow(new java.io.IOException("stalled send")).when(session).sendMessage(any(BinaryMessage.class));
        doThrow(new java.io.IOException("stalled close")).when(session).close(RealtimeSessionOperations.SEND_FAILED);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(session);
        state.subscribe(Topic.TOPIC_PANEL_TICKETS);

        RealtimeEnvelope envelope = ticketInvalidated();

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, envelope));

        assertTrue(registry.get(session).isEmpty());
        verify(session).sendMessage(any(BinaryMessage.class));
        verify(session).close(RealtimeSessionOperations.SEND_FAILED);
    }

    @Test
    void terminalOpenSessionAfterFailedCloseIsNotMatchedOrUnregisteredByLaterPublish() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeCodec codec = new RealtimeCodec(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            codec,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            inlineExecutor()
        );
        WebSocketSession session = openSession("close-throws-open");
        doThrow(new java.io.IOException("stalled send")).when(session).sendMessage(any(BinaryMessage.class));
        doThrow(new java.io.IOException("stalled close")).when(session).close(RealtimeSessionOperations.SEND_FAILED);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(session);
        state.subscribe(Topic.TOPIC_PANEL_TICKETS);

        RealtimeEnvelope envelope = ticketInvalidated();

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, envelope));

        assertSame(state, registry.get(session).orElseThrow());
        assertTrue(state.isClosing());
        assertTrue(registry.isTerminal(session));
        verify(session).sendMessage(any(BinaryMessage.class));

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, envelope));

        assertSame(state, registry.get(session).orElseThrow());
        assertTrue(registry.isTerminal(session));
        assertFalse(registry.get(session).isEmpty());
        verify(session, times(1)).sendMessage(any(BinaryMessage.class));
    }

    @Test
    void eachMatchingSessionReceivesFullPayloadBytes() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeCodec codec = new RealtimeCodec(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            codec,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            inlineExecutor()
        );

        WebSocketSession firstSession = openSession("first");
        RealtimeConnectionState firstState = registry.register(firstSession);
        firstState.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(firstSession);
        firstState.subscribe(Topic.TOPIC_PANEL_TICKETS);

        WebSocketSession secondSession = openSession("second");
        RealtimeConnectionState secondState = registry.register(secondSession);
        secondState.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(secondSession);
        secondState.subscribe(Topic.TOPIC_PANEL_TICKETS);

        RealtimeEnvelope envelope = ticketInvalidated();

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, envelope));

        ArgumentCaptor<BinaryMessage> firstCaptor = ArgumentCaptor.forClass(BinaryMessage.class);
        ArgumentCaptor<BinaryMessage> secondCaptor = ArgumentCaptor.forClass(BinaryMessage.class);
        verify(firstSession).sendMessage(firstCaptor.capture());
        verify(secondSession).sendMessage(secondCaptor.capture());

        byte[] firstPayload = payload(firstCaptor.getValue());
        byte[] secondPayload = payload(secondCaptor.getValue());
        assertArrayEquals(firstPayload, secondPayload);
        assertEquals("ticket-1", RealtimeEnvelope.parseFrom(firstPayload).getPanelInvalidated().getResourceId());
        assertEquals("ticket-1", RealtimeEnvelope.parseFrom(secondPayload).getPanelInvalidated().getResourceId());
    }

    @Test
    void invalidTopicPayloadCombinationIsDroppedBeforeDelivery() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeCodec codec = new RealtimeCodec(properties, Clock.systemUTC());
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            codec,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            inlineExecutor()
        );
        WebSocketSession session = openSession("matching");
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(session);
        state.subscribe(Topic.TOPIC_PANEL_TICKETS);

        RealtimeEnvelope envelope = RealtimeEnvelope.newBuilder()
            .setPermissionInvalidated(PermissionInvalidatedEvent.newBuilder().build())
            .build();

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, envelope));

        verify(session, never()).sendMessage(any(BinaryMessage.class));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "invalid_outbound_payload", "topic", Topic.TOPIC_PANEL_TICKETS.name()));
    }

    @Test
    void validMinecraftInvalidationPayloadIsDelivered() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeCodec codec = new RealtimeCodec(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            codec,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            inlineExecutor()
        );
        WebSocketSession session = openSession("minecraft");
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server("server-a")));
        registry.onAuthenticated(session);
        state.subscribe(Topic.TOPIC_MINECRAFT_PERMISSIONS);

        RealtimeEnvelope envelope = RealtimeEnvelope.newBuilder()
            .setPermissionInvalidated(PermissionInvalidatedEvent.newBuilder().build())
            .build();

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_MINECRAFT_PERMISSIONS, envelope));

        verify(session).sendMessage(any(BinaryMessage.class));
    }

    @Test
    void aFullDispatchQueueClosesTheSubscribersThatMissTheEventSoTheyReconnectAndResync() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, new RealtimeMessageRateLimiter(properties, Clock.systemUTC()), new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        InProcessRealtimeEventDispatcher dispatcher = new InProcessRealtimeEventDispatcher(
            registry,
            new RealtimeCodec(properties, Clock.systemUTC()),
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeTopicPayloadValidator(),
            fullExecutor()
        );
        WebSocketSession subscriber = openSession("subscriber");
        RealtimeConnectionState subscriberState = registry.register(subscriber);
        subscriberState.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(subscriber);
        subscriberState.subscribe(Topic.TOPIC_PANEL_TICKETS);
        WebSocketSession otherTopic = openSession("other-topic");
        RealtimeConnectionState otherTopicState = registry.register(otherTopic);
        otherTopicState.authenticate(RealtimePrincipal.panel(server("server-a"), "staff@example.com", "session-id"));
        registry.onAuthenticated(otherTopic);

        dispatcher.publish(new RealtimeOutboundEvent("server-a", Topic.TOPIC_PANEL_TICKETS, ticketInvalidated()));

        verify(subscriber).close(RealtimeSessionOperations.OVERLOADED);
        verify(otherTopic, never()).close(any(CloseStatus.class));
        verify(subscriber, never()).sendMessage(any(BinaryMessage.class));
        assertTrue(subscriberState.isClosing());
        assertEquals(1.0, realtimeEventCount(meterRegistry, "dispatch_overflow"));
    }

    private static RealtimeEnvelope ticketInvalidated() {
        return RealtimeEnvelope.newBuilder()
            .setPanelInvalidated(PanelInvalidatedEvent.newBuilder()
                .setResource(PanelResource.PANEL_RESOURCE_TICKETS)
                .setResourceId("ticket-1"))
            .build();
    }

    private RealtimeDispatchExecutor inlineExecutor() {
        return new RealtimeDispatchExecutor(new RealtimeProperties(), new SimpleMeterRegistry()) {
            @Override
            public boolean tryExecute(String serverId, Runnable task) {
                task.run();
                return true;
            }
        };
    }

    private RealtimeDispatchExecutor fullExecutor() {
        return new RealtimeDispatchExecutor(new RealtimeProperties(), new SimpleMeterRegistry()) {
            @Override
            public boolean tryExecute(String serverId, Runnable task) {
                return false;
            }
        };
    }

    private byte[] payload(BinaryMessage message) {
        byte[] payload = new byte[message.getPayloadLength()];
        message.getPayload().get(payload);
        return payload;
    }

    private WebSocketSession openSession(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return session;
    }

    private Server server(String id) {
        Server server = TestServers.server("server", "admin@example.com");
        server.setId(id);
        return server;
    }
}
