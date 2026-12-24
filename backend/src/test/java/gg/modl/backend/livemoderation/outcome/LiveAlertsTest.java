package gg.modl.backend.livemoderation.outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.player.dto.response.StaffNoticeView;
import gg.modl.backend.player.service.StaffNotices;
import gg.modl.backend.player.service.SyncProtoFactory;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.support.MutableClock;
import gg.modl.proto.modl.v1.SyncStaffNotification;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveAlertsTest {
    private final StaffNotices staffNotices = mock(StaffNotices.class);
    private final SyncProtoFactory protos = mock(SyncProtoFactory.class);
    private final AutomodDigest digest = mock(AutomodDigest.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
    private LiveAlerts alerts;

    @BeforeEach
    void setUp() {
        when(staffNotices.livePriorityAlert(anyString(), anyString(), anyString(), any())).thenReturn(mock(StaffNoticeView.class));
        when(protos.toStaffNotification(any())).thenReturn(SyncStaffNotification.getDefaultInstance());
        alerts = new LiveAlerts(staffNotices, protos, mock(RealtimeEventPublisher.class),
            mock(InstanceContext.class), digest, clock);
    }

    @Test
    void priorityAlertsReachStaffAtMostOncePerPlayerAndKindPerHour() {
        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", null);
        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", null);
        clock.advance(Duration.ofMinutes(59));
        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", null);

        verify(staffNotices, times(1)).livePriorityAlert(anyString(), anyString(), anyString(), any());
        verify(digest, times(1)).priorityAlert(any(), anyString(), anyString(), any());

        clock.advance(Duration.ofMinutes(1));
        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", null);

        verify(staffNotices, times(2)).livePriorityAlert(anyString(), anyString(), anyString(), any());
    }

    @Test
    void otherPlayersAndKindsAreThrottledSeparately() {
        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", null);
        alerts.priority(LiveAlertKind.THREATS, "player-1", "Alex", "lobby", null);
        alerts.priority(LiveAlertKind.SELF_HARM, "player-2", "Sam", "lobby", null);

        verify(staffNotices, times(3)).livePriorityAlert(anyString(), anyString(), anyString(), any());
    }

    @Test
    void anEnabledAlertIsOwedUntilItWasSentInTheLastHour() {
        Set<LiveAlertKind> both = Set.of(LiveAlertKind.SELF_HARM, LiveAlertKind.THREATS);
        assertThat(alerts.owed(both, "player-1")).isEqualTo(both);

        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", null);

        assertThat(alerts.owed(both, "player-1")).containsExactly(LiveAlertKind.THREATS);
        assertThat(alerts.owed(Set.of(LiveAlertKind.SELF_HARM), "player-1")).isEmpty();
        assertThat(alerts.owed(both, "player-2")).isEqualTo(both);

        clock.advance(LiveAlerts.PRIORITY_INTERVAL);
        assertThat(alerts.owed(both, "player-1")).isEqualTo(both);
    }

    @Test
    void theTicketTravelsWithTheAlert() {
        alerts.priority(LiveAlertKind.SELF_HARM, "player-1", "Alex", "lobby", "CHAT-1");

        verify(staffNotices).livePriorityAlert("self-harm", "Alex", "lobby", "CHAT-1");
        verify(digest).priorityAlert(LiveAlertKind.SELF_HARM, "Alex", "lobby", "CHAT-1");
    }
}
