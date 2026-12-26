package gg.modl.backend.realtime.schedule;

import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.realtime.auth.RealtimeClientKind;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.auth.RealtimeTopicAuthorizer;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry.RealtimeConnectionSnapshot;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCloseStatuses;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.Topic;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;

@Component
@RequiredArgsConstructor
public class RealtimePanelAuthorizationSweeper {
    static final long INTERVAL_MILLIS = 30_000;
    private static final String REVOCATION_PHASE = "resweep";
    private static final CloseStatus SESSION_ENDED =
        RealtimeCloseStatuses.of(RealtimeCloseCode.REALTIME_CLOSE_CODE_SESSION_ENDED, "Panel session ended");
    private static final String SESSION_ENDED_REASON = "panel_session_ended";

    private final RealtimeProperties properties;
    private final RealtimeConnectionRegistry connectionRegistry;
    private final RealtimeTopicAuthorizer topicAuthorizer;
    private final RealtimeMetrics metrics;
    private final SessionService sessionService;
    private final RealtimeSessionOperations sessionOperations;
    private final RealtimeCodec codec;

    @Scheduled(fixedDelay = INTERVAL_MILLIS)
    public void enforcePanelAuthorization() {
        if (!properties.isEnabled()) {
            return;
        }

        List<RealtimeConnectionSnapshot> panelConnections = connectionRegistry.snapshot().stream()
            .filter(snapshot -> snapshot.state().isAuthenticated()
                && snapshot.state().getClientKind() == RealtimeClientKind.PANEL)
            .toList();
        Set<String> liveSessionIds = liveSessionIds(panelConnections);
        for (RealtimeConnectionSnapshot snapshot : panelConnections) {
            RealtimeConnectionState state = snapshot.state();
            String sessionId = state.getPrincipal().sessionId();
            if (sessionId == null || !liveSessionIds.contains(sessionId)) {
                sessionOperations.requestClose(snapshot.session(), state, SESSION_ENDED, SESSION_ENDED_REASON);
                continue;
            }
            reconcile(snapshot);
        }
    }

    private Set<String> liveSessionIds(List<RealtimeConnectionSnapshot> panelConnections) {
        List<RealtimePrincipal> principals = panelConnections.stream()
            .map(snapshot -> snapshot.state().getPrincipal())
            .filter(principal -> principal.sessionId() != null)
            .toList();
        return principals.isEmpty() ? Set.of() : sessionService.activeSessionIds(principals.getFirst().server(),
            principals.stream().map(RealtimePrincipal::sessionId).collect(Collectors.toSet()));
    }

    private void reconcile(RealtimeConnectionSnapshot snapshot) {
        RealtimeConnectionState state = snapshot.state();
        RealtimePrincipal principal = state.getPrincipal();
        Set<Topic> subscribed = state.getSubscriptions();
        boolean gained = false;
        for (Topic topic : state.requestedTopics()) {
            boolean allowed = topicAuthorizer.canSubscribe(principal, topic);
            if (allowed && !subscribed.contains(topic)) {
                state.subscribe(topic);
                gained = true;
            } else if (!allowed && subscribed.contains(topic)) {
                state.unsubscribe(topic);
                metrics.recordTopicRefused(state, topic, REVOCATION_PHASE);
            }
        }
        if (gained) {
            sessionOperations.deliver(snapshot.session(), state, codec.resyncAdvice());
        }
    }
}
