package gg.modl.backend.realtime.metrics;

import gg.modl.backend.realtime.dispatch.RealtimeOutboundEvent;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.proto.modl.v1.Topic;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;

@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeMetrics {
    private static final String EVENTS_COUNTER = "modl.realtime.events";
    private static final String TRANSPORT_TOPIC = "transport";
    private static final String UNSET = "none";
    private static final String TOPIC_AUTH_FAILURE = "topic_auth_failure";

    private final MeterRegistry meterRegistry;
    private final AtomicBoolean dispatchOverflowing = new AtomicBoolean();

    public void recordConnect() {
        increment("connect");
    }

    public void recordDisconnect(CloseStatus status) {
        incrementReason("disconnect", closeReason(status));
    }

    public void recordAuthFailure(String reason) {
        increment("auth_failure");
        log.info("Realtime websocket auth failed reason={}", reason);
    }

    public void recordTopicRefused(RealtimeConnectionState state, Topic topic, String phase) {
        incrementPhase(TOPIC_AUTH_FAILURE, phase);
        log.debug(
            "Realtime topic refused connectionId={} serverId={} topic={} phase={}",
            state.getConnectionId(),
            state.getServerId(),
            topic,
            phase
        );
    }

    public void recordInvalidTopic(RealtimeConnectionState state, Topic topic, String phase) {
        incrementPhase(TOPIC_AUTH_FAILURE, phase);
        log.warn(
            "Realtime invalid topic requested connectionId={} serverId={} topic={} phase={}",
            state.getConnectionId(),
            state.getServerId(),
            topic,
            phase
        );
    }

    public void recordReject(RealtimeConnectionState state, RealtimeRejectReason reason) {
        incrementReason("reject", reason.getTag());
        log.atLevel(reason.getLevel())
            .log("Realtime websocket rejected connectionId={} reason={}", state.getConnectionId(), reason.getTag());
    }

    public void recordDispatchAccepted() {
        dispatchOverflowing.set(false);
    }

    public void recordDispatchOverflow(String serverId) {
        increment("dispatch_overflow");
        if (dispatchOverflowing.compareAndSet(false, true)) {
            log.warn("Realtime dispatch queue is full serverId={}; closing its connections so they reconnect and resync", serverId);
        }
    }

    public void recordUnauthenticatedConnectionRejected(String scope) {
        incrementReason("unauthenticated_connection_rejected", scope);
        log.warn("Realtime websocket rejected pre-auth connection scope={}", scope);
    }

    public void recordAck(RealtimeConnectionState state, String eventId) {
        increment("ack");
        log.debug("Realtime websocket ack connectionId={} eventId={}", state.getConnectionId(), eventId);
    }

    public void recordSendAttempt(RealtimeConnectionState state, RealtimeOutboundEvent event) {
        incrementTopic("send_attempt", event.topic().name());
        log.debug(
            "Realtime send attempt connectionId={} serverId={} topic={}",
            state.getConnectionId(),
            event.serverId(),
            event.topic()
        );
    }

    public void recordSendSuccess(RealtimeConnectionState state, RealtimeOutboundEvent event) {
        incrementTopic("send_success", event.topic().name());
        log.debug(
            "Realtime send success connectionId={} serverId={} topic={}",
            state.getConnectionId(),
            event.serverId(),
            event.topic()
        );
    }

    public void recordSendFailure(RealtimeConnectionState state, RealtimeOutboundEvent event, Throwable exception) {
        incrementTopic("send_failure", event.topic().name());
        log.warn(
            "Realtime send failed connectionId={} serverId={} topic={}",
            state.getConnectionId(),
            event.serverId(),
            event.topic(),
            exception
        );
    }

    public void recordInvalidOutboundPayload(RealtimeOutboundEvent event, Object payloadCase) {
        incrementTopic("invalid_outbound_payload", event.topic().name());
        log.warn(
            "Realtime outbound event rejected due to invalid topic/payload combination serverId={} topic={} payloadCase={}",
            event.serverId(),
            event.topic(),
            payloadCase
        );
    }

    public void recordTransportSendSuccess(RealtimeConnectionState state) {
        incrementTopic("send_success", TRANSPORT_TOPIC);
        log.debug("Realtime transport send success connectionId={}", state.getConnectionId());
    }

    public void recordTransportSendFailure(RealtimeConnectionState state, Throwable exception) {
        RealtimeTransportFailure failure = RealtimeTransportFailure.of(exception);
        record("send_failure", TRANSPORT_TOPIC, failure.getTag(), UNSET);
        switch (failure) {
            case PEER_GONE -> log.debug("Realtime transport send failed, the peer is gone connectionId={} cause={}",
                state.getConnectionId(), describe(exception));
            case UNEXPECTED -> log.warn("Realtime transport send failed connectionId={}", state.getConnectionId(), exception);
        }
    }

    public void recordTransportError(RealtimeConnectionState state, Throwable exception) {
        RealtimeTransportFailure failure = RealtimeTransportFailure.of(exception);
        incrementReason("transport_error", failure.getTag());
        switch (failure) {
            case PEER_GONE -> log.info("Realtime websocket connection lost connectionId={} serverId={} cause={}",
                state.getConnectionId(), state.getServerId(), describe(exception));
            case UNEXPECTED -> log.warn("Realtime websocket transport error connectionId={}", state.getConnectionId(), exception);
        }
    }

    public void recordTimeoutClose(RealtimeConnectionState state) {
        increment("timeout_close");
        log.info("Realtime websocket heartbeat timed out connectionId={} serverId={}", state.getConnectionId(), state.getServerId());
    }

    public void recordReconnectClose(RealtimeConnectionState state, String reason) {
        incrementReason("reconnect_close", reason);
        log.info("Realtime websocket closed for reconnect connectionId={} reason={}", state.getConnectionId(), reason);
    }

    private void increment(String event) {
        record(event, UNSET, UNSET, UNSET);
    }

    private void incrementTopic(String event, String topic) {
        record(event, topic, UNSET, UNSET);
    }

    private void incrementReason(String event, String reason) {
        record(event, UNSET, reason, UNSET);
    }

    private void incrementPhase(String event, String phase) {
        record(event, UNSET, UNSET, phase);
    }

    private void record(String event, String topic, String reason, String phase) {
        meterRegistry.counter(EVENTS_COUNTER, "event", event, "topic", topic, "reason", reason, "phase", phase).increment();
    }

    private static String describe(Throwable exception) {
        String message = exception.getMessage();
        String type = exception.getClass().getSimpleName();
        return message == null || message.isBlank() ? type : type + ": " + message;
    }

    private static String closeReason(CloseStatus status) {
        if (status == null) {
            return UNSET;
        }
        return switch (status.getCode()) {
            case 1000 -> "normal";
            case 1001 -> "going_away";
            default -> "abnormal";
        };
    }
}
