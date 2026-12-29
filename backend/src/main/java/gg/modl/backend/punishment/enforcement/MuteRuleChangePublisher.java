package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.SyncRequestReason;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MuteRuleChangePublisher {
    private final UnitOfWork unitOfWork;
    private final RealtimeEventPublisher realtimePublisher;
    private final ApplicationEventPublisher events;

    public void afterCommit(Server server) {
        unitOfWork.afterCommit(() -> {
            events.publishEvent(new MuteRulesChanged());
            realtimePublisher.requestSync(server, SyncRequestReason.SYNC_REQUEST_REASON_MUTE_RULES_CHANGED);
        });
    }
}
