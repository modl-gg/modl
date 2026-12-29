package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.decision.AiDecision;
import gg.modl.backend.ai.decision.AiDecisions;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeDecision;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.ticket.service.ClosedTicket;
import gg.modl.backend.ticket.service.TicketClosureListener;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class AutomodClosureDecider implements TicketClosureListener {
    private final AutomodEpisodeRepository episodes;
    private final AgreementRecorder agreements;
    private final AiDecisions decisions;
    private final Clock clock;

    public AutomodClosureDecider(AutomodEpisodeRepository episodes, AgreementRecorder agreements, AiDecisions decisions, Clock clock) {
        this.episodes = episodes;
        this.agreements = agreements;
        this.decisions = decisions;
        this.clock = clock;
    }

    @Override
    public void closedWithoutAction(ClosedTicket closed, PunishmentIssuer closedBy) {
        if (!AutomodTickets.mayBe(closed.type(), closed.creatorName())) {
            return;
        }
        String ticketId = closed.id();
        if (episodes.findTicket(ticketId).isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        boolean decided = false;
        for (AutomodEpisodeRow episode : episodes.findByTicket(ticketId)) {
            if (episode.decision() == EpisodeDecision.PENDING && episode.punishmentId() == null) {
                decided |= agreements.decideInUnit(episode, false, closedBy.name(), now, null);
            }
        }
        if (decided) {
            decisions.suggestionDecided(ticketId, null, AiDecision.DISMISSED, closedBy);
        }
    }
}
