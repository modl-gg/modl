package gg.modl.backend.ai.decision;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.punishment.service.AutomatedJudgementDecided;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiDecisions {
    private final UnitOfWork unitOfWork;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public void suggestionDecided(String ticketId, @Nullable String punishmentId, AiDecision decision, PunishmentIssuer decidedBy) {
        AiSuggestionDecided decided = new AiSuggestionDecided(ticketId, punishmentId, decision, decidedBy.id(), decidedBy.name(),
            clock.instant());
        unitOfWork.afterCommit(() -> events.publishEvent(decided));
    }

    @EventListener
    public void judgementDecided(AutomatedJudgementDecided decided) {
        events.publishEvent(new AiSuggestionDecided(decided.ticketId(), decided.punishmentId(), AiDecision.of(decided.outcome()),
            decided.decidedByStaffId(), decided.decidedByName(), decided.decidedAt()));
    }
}
