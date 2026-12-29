package gg.modl.backend.livemoderation.outcome;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.AutomodTicketRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.ClosedTicket;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutomodClosureDeciderTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final PunishmentIssuer ALICE = PunishmentIssuer.staff("Alice", "staff-alice");
    private static final ClosedTicket AUTOMOD_TICKET = new ClosedTicket("CHAT-1", TicketCategory.CHAT, AutomodTickets.CREATOR);

    private final AutomodEpisodeRepository episodes = mock(AutomodEpisodeRepository.class);
    private final AgreementRecorder agreements = mock(AgreementRecorder.class);
    private final AiDecisions decisions = mock(AiDecisions.class);
    private final AutomodClosureDecider decider = new AutomodClosureDecider(episodes, agreements, decisions, new MutableClock(NOW));

    @BeforeEach
    void setUp() {
        when(episodes.findTicket("CHAT-1")).thenReturn(Optional.of(new AutomodTicketRow("CHAT-1", "p1", "4", NOW, NOW, 2, 0)));
        when(agreements.decideInUnit(any(), anyBoolean(), anyString(), any(), isNull())).thenReturn(true);
    }

    @Test
    void closingAnAutomodTicketWithoutActionDisagreesWithEveryPendingEpisodeAndReportsOnce() {
        AutomodEpisodeRow first = episode("E-1", EpisodeDecision.PENDING, null);
        AutomodEpisodeRow second = episode("E-2", EpisodeDecision.PENDING, null);
        when(episodes.findByTicket("CHAT-1")).thenReturn(List.of(first, second));

        decider.closedWithoutAction(AUTOMOD_TICKET, ALICE);

        verify(agreements).decideInUnit(first, false, "Alice", NOW, null);
        verify(agreements).decideInUnit(second, false, "Alice", NOW, null);
        verify(decisions, times(1)).suggestionDecided("CHAT-1", null, AiDecision.DISMISSED, ALICE);
    }

    @Test
    void episodesWithAnAutomatedPunishmentOrADecisionAreLeftAlone() {
        when(episodes.findByTicket("CHAT-1")).thenReturn(List.of(episode("E-1", EpisodeDecision.PENDING, "P-1"),
            episode("E-2", EpisodeDecision.AGREED, null)));

        decider.closedWithoutAction(AUTOMOD_TICKET, ALICE);

        verify(agreements, never()).decideInUnit(any(), anyBoolean(), any(), any(), any());
        verify(decisions, never()).suggestionDecided(any(), any(), any(), any());
    }

    @Test
    void aTicketThatCannotBeAutomodIsIgnoredWithoutAQuery() {
        decider.closedWithoutAction(new ClosedTicket("SUPPORT-1", TicketCategory.SUPPORT, AutomodTickets.CREATOR), ALICE);
        decider.closedWithoutAction(new ClosedTicket("CHAT-2", TicketCategory.CHAT, "Steve"), ALICE);

        verifyNoInteractions(episodes);
    }

    @Test
    void aChatTicketByTheModeratorWithoutAnAutomodRecordIsIgnored() {
        when(episodes.findTicket("CHAT-3")).thenReturn(Optional.empty());

        decider.closedWithoutAction(new ClosedTicket("CHAT-3", TicketCategory.CHAT, AutomodTickets.CREATOR), ALICE);

        verify(episodes, never()).findByTicket(eq("CHAT-3"));
    }

    private static AutomodEpisodeRow episode(String id, EpisodeDecision decision, @Nullable String punishmentId) {
        return new AutomodEpisodeRow(id, "CHAT-1", "p1", "4", EpisodeSource.CHAT, NOW, List.of(), null, decision, null, null,
            punishmentId, "fingerprint");
    }
}
