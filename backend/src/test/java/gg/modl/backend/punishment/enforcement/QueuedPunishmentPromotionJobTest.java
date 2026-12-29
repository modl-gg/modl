package gg.modl.backend.punishment.enforcement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

class QueuedPunishmentPromotionJobTest {
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentPromotion promotion = mock(PunishmentPromotion.class);
    private final Server server = mock(Server.class);
    private final QueuedPunishmentPromotionJob job = new QueuedPunishmentPromotionJob(punishments, promotion,
        mock(InstanceContext.class), mock(ScheduledDatabaseJobs.class), Clock.systemUTC());

    @Test
    void aPlayerThatFailsHoldsNobodyElseBackAndIsTriedAgain() {
        when(punishments.findOnlinePlayersWithQueued(any(), anyInt())).thenReturn(List.of("broken", "waiting"));
        when(promotion.promote(server, "broken")).thenThrow(new IllegalStateException("damaged row")).thenReturn(List.of("MUTE0001"));
        when(promotion.promote(server, "waiting")).thenReturn(List.of("MUTE0002")).thenReturn(List.of());

        assertThatThrownBy(() -> job.promoteDue(server)).hasMessage("damaged row");
        verify(promotion).promote(server, "waiting");

        assertThat(job.promoteDue(server)).isEqualTo(1);
    }

    @Test
    void aMissedPromotionSendsTheNextPassThroughEveryQueue() {
        when(punishments.findOnlinePlayersWithQueued(any(), anyInt())).thenReturn(List.of()).thenReturn(List.of("waiting"));
        when(promotion.promote(server, "waiting")).thenReturn(List.of("MUTE0001"));
        assertThat(job.promoteDue(server)).isZero();
        assertThat(job.promoteDue(server)).isZero();

        job.promotionMissed();

        assertThat(job.promoteDue(server)).isEqualTo(1);
    }

    @Test
    void aPassEndsWhenPlayerAfterPlayerFails() {
        when(punishments.findOnlinePlayersWithQueued(any(), anyInt())).thenReturn(List.of("a", "b", "c", "d"));
        when(promotion.promote(any(Server.class), anyString())).thenThrow(new IllegalStateException("database is gone"));

        assertThatThrownBy(() -> job.promoteDue(server)).hasMessage("database is gone");

        verify(promotion, times(QueuedPunishmentPromotionJob.FAILURES_IN_A_ROW)).promote(any(Server.class), anyString());
        verify(promotion, never()).promote(server, "d");
    }
}
