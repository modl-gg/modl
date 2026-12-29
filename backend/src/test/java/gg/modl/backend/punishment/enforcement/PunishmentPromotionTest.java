package gg.modl.backend.punishment.enforcement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.punishment.repository.PlayerPunishmentLock;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class PunishmentPromotionTest {
    private static final String PLAYER = "player";

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PunishmentPromotion promotion = new PunishmentPromotion(unitOfWork, Clock.systemUTC(), punishments,
        mock(PlayerPunishmentLock.class), mock(PlayerStatusCalculator.class), mock(PunishmentRealtimePublisher.class),
        mock(PunishmentTypeService.class), mock(MuteChannelRules.class), events);

    @Test
    void aPromotionThatFailsAfterTheCommitIsReportedAsMissed() {
        when(punishments.hasQueuedWhileOnline(PLAYER)).thenReturn(true);
        when(punishments.findEnforcementRelevant(any(), any()))
            .thenThrow(new DatabaseBusyException("busy", DatabaseBusyException.POOL_RETRY_AFTER));

        unitOfWork.write(() -> promotion.promoteAfterCommit(server, PLAYER));

        verify(events).publishEvent(new PromotionMissed());
    }

    @Test
    void aPlayerWithoutAQueueMissesNothing() {
        unitOfWork.write(() -> promotion.promoteAfterCommit(server, PLAYER));

        verify(punishments).hasQueuedWhileOnline(PLAYER);
        verifyNoInteractions(events);
    }
}
