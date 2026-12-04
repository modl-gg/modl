package gg.modl.backend.realtime.metrics;

import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.proto.modl.v1.Topic;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.WebSocketSession;

class RealtimeMetricsTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(RealtimeMetrics.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
    private Level previousLevel;

    @BeforeEach
    void captureLogs() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(appender);
        logger.setLevel(previousLevel);
    }

    @Test
    void aRefusedTopicIsCountedWithoutAWarning() {
        RealtimeConnectionState state = state();

        metrics.recordTopicRefused(state, Topic.TOPIC_PANEL_SETTINGS, "handshake");
        metrics.recordTopicRefused(state, Topic.TOPIC_PANEL_STAFF, "resweep");

        assertEquals(2.0, realtimeEventCount(meterRegistry, "topic_auth_failure"));
        assertFalse(hasWarning());
    }

    @Test
    void anInvalidTopicIsCountedAndWarned() {
        metrics.recordInvalidTopic(state(), Topic.TOPIC_UNSPECIFIED, "subscribe");

        assertEquals(1.0, realtimeEventCount(meterRegistry, "topic_auth_failure", "phase", "subscribe"));
        assertTrue(hasWarning());
    }

    @Test
    void anAuthenticationFailureIsCountedWithoutAWarning() {
        metrics.recordAuthFailure("Panel session expired");

        assertEquals(1.0, realtimeEventCount(meterRegistry, "auth_failure"));
        assertFalse(hasWarning());
    }

    @Test
    void routineRejectsAreCountedWithoutAWarning() {
        RealtimeConnectionState state = state();

        metrics.recordReject(state, RealtimeRejectReason.HANDSHAKE_TIMEOUT);
        metrics.recordReject(state, RealtimeRejectReason.RATE_LIMITED);
        metrics.recordReject(state, RealtimeRejectReason.MISSING_CLIENT_HELLO);

        assertEquals(1.0, realtimeEventCount(meterRegistry, "reject", "reason", "handshake_timeout"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "reject", "reason", "rate_limited"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "reject", "reason", "missing_client_hello"));
        assertFalse(hasWarning());
    }

    @Test
    void aProtocolViolationRejectIsStillWarned() {
        metrics.recordReject(state(), RealtimeRejectReason.MALFORMED_FRAME);

        assertEquals(1.0, realtimeEventCount(meterRegistry, "reject", "reason", "malformed_frame"));
        assertTrue(hasWarning());
    }

    @Test
    void aDispatchOverflowEpisodeWarnsOnceUntilATaskIsAcceptedAgain() {
        metrics.recordDispatchOverflow("instance");
        metrics.recordDispatchOverflow("instance");
        assertEquals(1, warnings().size());

        metrics.recordDispatchAccepted();
        metrics.recordDispatchOverflow("instance");

        assertEquals(2, warnings().size());
        assertEquals(3.0, realtimeEventCount(meterRegistry, "dispatch_overflow"));
    }

    @Test
    void aPeerThatIsGoneIsOneInfoLineWithoutAStackTrace() {
        RealtimeConnectionState state = state();

        metrics.recordTransportError(state, new EOFException());
        metrics.recordTransportError(state, new IOException(new ClosedChannelException()));
        metrics.recordTransportSendFailure(state, new IOException(new ClosedChannelException()));

        assertFalse(hasWarning());
        assertTrue(List.copyOf(appender.list).stream().allMatch(event -> event.getThrowableProxy() == null));
        assertEquals(2, List.copyOf(appender.list).stream().filter(event -> event.getLevel() == Level.INFO).count());
        assertEquals(2.0, realtimeEventCount(meterRegistry, "transport_error", "reason", "peer_gone"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "send_failure", "topic", "transport", "reason", "peer_gone"));
    }

    @Test
    void anUnexpectedTransportFailureIsWarnedWithItsStackTrace() {
        RealtimeConnectionState state = state();

        metrics.recordTransportError(state, new IllegalStateException("broken transport"));
        metrics.recordTransportSendFailure(state, new IOException("frame encoder failed"));

        assertEquals(2, warnings().size());
        assertTrue(warnings().stream().allMatch(event -> event.getThrowableProxy() != null));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "transport_error", "reason", "unexpected"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "send_failure", "topic", "transport", "reason", "unexpected"));
    }

    private boolean hasWarning() {
        return !warnings().isEmpty();
    }

    private List<ILoggingEvent> warnings() {
        return List.copyOf(appender.list).stream()
            .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
            .toList();
    }

    private static RealtimeConnectionState state() {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn("metrics");
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return new RealtimeConnectionRegistry(new RealtimeProperties(), Clock.systemUTC()).register(session);
    }
}
