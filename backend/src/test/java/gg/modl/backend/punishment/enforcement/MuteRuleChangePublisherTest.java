package gg.modl.backend.punishment.enforcement;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.SyncRequestReason;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class MuteRuleChangePublisherTest {
    @Test
    void aRuleChangeReachesTheQueuesAndThePlugins() {
        Server server = TestServers.server("Demo", "owner@example.com");
        RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

        ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
        MuteRuleChangePublisher publisher = new MuteRuleChangePublisher(unitOfWork, realtime, events);

        unitOfWork.write(() -> {
            publisher.afterCommit(server);
            verifyNoInteractions(realtime, events);
        });

        verify(events).publishEvent(new MuteRulesChanged());
        verify(realtime).requestSync(server, SyncRequestReason.SYNC_REQUEST_REASON_MUTE_RULES_CHANGED);
    }
}
