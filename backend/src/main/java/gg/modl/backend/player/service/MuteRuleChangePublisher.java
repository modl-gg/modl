package gg.modl.backend.player.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.SyncRequestReason;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MuteRuleChangePublisher {
    private final UnitOfWork unitOfWork;
    private final RealtimeEventPublisher realtimePublisher;

    public void afterCommit(Server server) {
        unitOfWork.afterCommit(() -> realtimePublisher.requestSync(server, SyncRequestReason.SYNC_REQUEST_REASON_MUTE_RULES_CHANGED));
    }
}
