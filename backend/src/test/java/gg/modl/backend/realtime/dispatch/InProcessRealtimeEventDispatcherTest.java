package gg.modl.backend.realtime.dispatch;

import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelInvalidatedEvent;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PermissionInvalidatedEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class InProcessRealtimeEventDispatcherTest {
    private static final int ORDERED_EVENTS = 200;
    private static final long WAIT_SECONDS = 10;

    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeTestGraph graph = RealtimeTestGraph.create(properties, Clock.systemUTC());
    private final RealtimeConnectionRegistry registry = graph.registry();
    private final SimpleMeterRegistry meters = graph.meters();

    @Test
    void anEventReachesOnlyAuthenticatedSubscribersOfItsTopic() throws Exception {
        WebSocketSession subscriber = RealtimeSockets.open("subscriber");
        connect(subscriber, Topic.TOPIC_PANEL_TICKETS);
        WebSocketSession otherTopic = RealtimeSockets.open("other-topic");
        connect(otherTopic, Topic.TOPIC_PANEL_AUDIT);
        WebSocketSession unauthenticated = RealtimeSockets.open("unauthenticated");
        registry.register(unauthenticated).subscribe(Topic.TOPIC_PANEL_TICKETS);

        dispatcher(inline()).publish(ticketInvalidated("ticket-1"));

        verify(subscriber).sendMessage(any(BinaryMessage.class));
        verify(otherTopic, never()).sendMessage(any());
        verify(unauthenticated, never()).sendMessage(any());
    }

    @Test
    void eventsArriveInTheOrderTheyWerePublished() throws Exception {
        List<String> received = new CopyOnWriteArrayList<>();
        CountDownLatch everyEvent = new CountDownLatch(ORDERED_EVENTS);
        WebSocketSession subscriber = RealtimeSockets.open("subscriber");
        doAnswer(call -> {
            received.add(envelopeIn(call.getArgument(0)).getPanelInvalidated().getResourceId());
            everyEvent.countDown();
            return null;
        }).when(subscriber).sendMessage(any(BinaryMessage.class));
        connect(subscriber, Topic.TOPIC_PANEL_TICKETS);
        RealtimeDispatchExecutor worker = new RealtimeDispatchExecutor(properties, meters);
        List<String> published = IntStream.range(0, ORDERED_EVENTS).mapToObj(index -> "ticket-" + index).toList();

        try {
            RealtimeEventDispatcher dispatcher = dispatcher(worker);
            published.forEach(ticketId -> dispatcher.publish(ticketInvalidated(ticketId)));
            assertThat(everyEvent.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } finally {
            worker.shutdown();
        }

        assertThat(received).isEqualTo(published);
    }

    @Test
    void aFailedSendEndsTheConnection() throws Exception {
        WebSocketSession session = RealtimeSockets.open("slow-client");
        when(session.isOpen()).thenReturn(true, true, true, false);
        doThrow(new IOException("stalled send")).when(session).sendMessage(any(BinaryMessage.class));
        doThrow(new IOException("stalled close")).when(session).close(RealtimeSessionOperations.SEND_FAILED);
        connect(session, Topic.TOPIC_PANEL_TICKETS);

        dispatcher(inline()).publish(ticketInvalidated("ticket-1"));

        assertThat(registry.get(session)).isEmpty();
        verify(session).sendMessage(any(BinaryMessage.class));
        verify(session).close(RealtimeSessionOperations.SEND_FAILED);
    }

    @Test
    void aTerminalConnectionWhoseCloseFailedGetsNoLaterEvent() throws Exception {
        WebSocketSession session = RealtimeSockets.open("close-throws-open");
        doThrow(new IOException("stalled send")).when(session).sendMessage(any(BinaryMessage.class));
        doThrow(new IOException("stalled close")).when(session).close(RealtimeSessionOperations.SEND_FAILED);
        RealtimeConnectionState state = connect(session, Topic.TOPIC_PANEL_TICKETS);
        RealtimeEventDispatcher dispatcher = dispatcher(inline());

        dispatcher.publish(ticketInvalidated("ticket-1"));
        assertThat(state.isClosing()).isTrue();
        dispatcher.publish(ticketInvalidated("ticket-2"));

        assertThat(registry.get(session)).containsSame(state);
        assertThat(registry.isTerminal(session)).isTrue();
        verify(session).sendMessage(any(BinaryMessage.class));
    }

    @Test
    void everySubscriberReceivesTheWholePayload() throws Exception {
        WebSocketSession first = RealtimeSockets.open("first");
        connect(first, Topic.TOPIC_PANEL_TICKETS);
        WebSocketSession second = RealtimeSockets.open("second");
        connect(second, Topic.TOPIC_PANEL_TICKETS);

        dispatcher(inline()).publish(ticketInvalidated("ticket-1"));

        RealtimeEnvelope delivered = envelopeSentTo(first);
        assertThat(delivered.getPanelInvalidated().getResourceId()).isEqualTo("ticket-1");
        assertThat(envelopeSentTo(second)).isEqualTo(delivered);
    }

    @Test
    void aPayloadThatDoesNotFitItsTopicIsDropped() throws Exception {
        WebSocketSession session = RealtimeSockets.open("subscriber");
        connect(session, Topic.TOPIC_PANEL_TICKETS);

        dispatcher(inline()).publish(new RealtimeOutboundEvent(Topic.TOPIC_PANEL_TICKETS, permissionInvalidated()));

        verify(session, never()).sendMessage(any());
        assertThat(realtimeEventCount(meters, "invalid_outbound_payload", "topic", Topic.TOPIC_PANEL_TICKETS.name())).isEqualTo(1);
    }

    @Test
    void aMinecraftServerReceivesItsInvalidations() throws Exception {
        WebSocketSession session = RealtimeSockets.open("minecraft");
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(TestServers.server("server", "admin@example.com")));
        state.subscribe(Topic.TOPIC_MINECRAFT_PERMISSIONS);

        dispatcher(inline()).publish(new RealtimeOutboundEvent(Topic.TOPIC_MINECRAFT_PERMISSIONS, permissionInvalidated()));

        verify(session).sendMessage(any(BinaryMessage.class));
    }

    @Test
    void aFullDispatchQueueClosesTheSubscribersThatMissTheEventSoTheyReconnectAndResync() throws Exception {
        WebSocketSession subscriber = RealtimeSockets.open("subscriber");
        RealtimeConnectionState subscriberState = connect(subscriber, Topic.TOPIC_PANEL_TICKETS);
        WebSocketSession otherTopic = RealtimeSockets.open("other-topic");
        connect(otherTopic, Topic.TOPIC_PANEL_AUDIT);

        dispatcher(full()).publish(ticketInvalidated("ticket-1"));

        verify(subscriber).close(RealtimeSessionOperations.OVERLOADED);
        verify(otherTopic, never()).close(any(CloseStatus.class));
        verify(subscriber, never()).sendMessage(any());
        assertThat(subscriberState.isClosing()).isTrue();
        assertThat(realtimeEventCount(meters, "dispatch_overflow")).isEqualTo(1);
    }

    @Test
    void theWorkerRefusesAndCountsWhatItsQueueCannotHold() throws InterruptedException {
        properties.setDispatchQueueCapacity(1);
        RealtimeDispatchExecutor worker = new RealtimeDispatchExecutor(properties, meters);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch released = new CountDownLatch(1);
        try {
            assertThat(worker.tryExecute(() -> {
                started.countDown();
                awaitQuietly(released);
            })).isTrue();
            assertThat(started.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

            assertThat(worker.tryExecute(() -> { })).isTrue();
            assertThat(worker.tryExecute(() -> { })).isFalse();
        } finally {
            released.countDown();
            worker.shutdown();
        }

        assertThat(meters.get("modl.realtime.dispatch.dropped").counter().count()).isEqualTo(1);
    }

    private RealtimeEventDispatcher dispatcher(RealtimeDispatchExecutor executor) {
        return new InProcessRealtimeEventDispatcher(registry, new RealtimeCodec(properties, Clock.systemUTC()), graph.metrics(),
            graph.operations(), new RealtimeTopicPayloadValidator(), executor);
    }

    private RealtimeConnectionState connect(WebSocketSession session, Topic topic) {
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.panel(TestServers.server("server", "admin@example.com"), "staff@example.com", "session-id"));
        state.subscribe(topic);
        return state;
    }

    private static RealtimeOutboundEvent ticketInvalidated(String ticketId) {
        return new RealtimeOutboundEvent(Topic.TOPIC_PANEL_TICKETS, RealtimeEnvelope.newBuilder()
            .setPanelInvalidated(PanelInvalidatedEvent.newBuilder()
                .setResource(PanelResource.PANEL_RESOURCE_TICKETS)
                .setResourceId(ticketId))
            .build());
    }

    private static RealtimeEnvelope permissionInvalidated() {
        return RealtimeEnvelope.newBuilder().setPermissionInvalidated(PermissionInvalidatedEvent.getDefaultInstance()).build();
    }

    private static RealtimeEnvelope envelopeSentTo(WebSocketSession session) throws IOException {
        ArgumentCaptor<BinaryMessage> sent = ArgumentCaptor.forClass(BinaryMessage.class);
        verify(session).sendMessage(sent.capture());
        return envelopeIn(sent.getValue());
    }

    private static RealtimeEnvelope envelopeIn(BinaryMessage message) throws IOException {
        return RealtimeEnvelope.parseFrom(message.getPayload().duplicate());
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private RealtimeDispatchExecutor inline() {
        return new RealtimeDispatchExecutor(properties, new SimpleMeterRegistry()) {
            @Override
            public boolean tryExecute(Runnable task) {
                task.run();
                return true;
            }
        };
    }

    private RealtimeDispatchExecutor full() {
        return new RealtimeDispatchExecutor(properties, new SimpleMeterRegistry()) {
            @Override
            public boolean tryExecute(Runnable task) {
                return false;
            }
        };
    }
}
