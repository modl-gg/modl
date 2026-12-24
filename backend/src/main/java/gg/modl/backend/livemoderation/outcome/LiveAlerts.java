package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.player.dto.response.StaffNoticeView;
import gg.modl.backend.player.service.StaffNotices;
import gg.modl.backend.player.service.SyncProtoFactory;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class LiveAlerts {
    static final Duration PRIORITY_INTERVAL = Duration.ofHours(1);
    static final int MAX_THROTTLED = 10_000;

    private final StaffNotices staffNotices;
    private final SyncProtoFactory syncProtoFactory;
    private final RealtimeEventPublisher publisher;
    private final InstanceContext instanceContext;
    private final AutomodDigest digest;
    private final Clock clock;
    private final Map<String, Instant> lastPriority = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Instant> eldest) {
            return size() > MAX_THROTTLED;
        }
    };

    public LiveAlerts(StaffNotices staffNotices, SyncProtoFactory syncProtoFactory, RealtimeEventPublisher publisher,
                      InstanceContext instanceContext, AutomodDigest digest, Clock clock) {
        this.staffNotices = staffNotices;
        this.syncProtoFactory = syncProtoFactory;
        this.publisher = publisher;
        this.instanceContext = instanceContext;
        this.digest = digest;
        this.clock = clock;
    }

    public void priority(LiveAlertKind kind, String playerId, String player, String serverName, @Nullable String ticketId) {
        if (!admitPriority(kind, playerId)) {
            return;
        }
        push(staffNotices.livePriorityAlert(kind.outcomeTarget(), player, serverName, ticketId));
        digest.priorityAlert(kind, player, serverName, ticketId);
    }

    public synchronized Set<LiveAlertKind> owed(Set<LiveAlertKind> enabled, String playerId) {
        Instant now = clock.instant();
        return enabled.stream().filter(kind -> !throttled(kind, playerId, now)).collect(Collectors.toUnmodifiableSet());
    }

    public void raid(String serverName, int players) {
        push(staffNotices.liveRaid(serverName, players));
        digest.raid(serverName, players);
    }

    private synchronized boolean admitPriority(LiveAlertKind kind, String playerId) {
        Instant now = clock.instant();
        if (throttled(kind, playerId, now)) {
            return false;
        }
        lastPriority.put(throttleKey(kind, playerId), now);
        return true;
    }

    private boolean throttled(LiveAlertKind kind, String playerId, Instant now) {
        Instant last = lastPriority.get(throttleKey(kind, playerId));
        return last != null && last.plus(PRIORITY_INTERVAL).isAfter(now);
    }

    private static String throttleKey(LiveAlertKind kind, String playerId) {
        return kind.name() + ':' + playerId;
    }

    private void push(StaffNoticeView notice) {
        publisher.pushStaffNotifications(instanceContext.instance(), List.of(syncProtoFactory.toStaffNotification(notice)));
    }
}
