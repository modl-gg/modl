package gg.modl.backend.ai.decision;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.player.data.punishment.Punishment;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiDecisions {
    private final UnitOfWork unitOfWork;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public void suggestionDecided(String ticketId, @Nullable String punishmentId, AiDecision decision, @Nullable String decidedBy) {
        publish(new AiSuggestionDecided(ticketId, punishmentId, decision, AuditActor.displayNameFor(decidedBy), clock.instant()));
    }

    public void judgementDecided(Punishment before, AiDecision decision, @Nullable String decidedBy) {
        if (!before.awaitsConfirmation()) {
            return;
        }
        publish(new AiSuggestionDecided(ticketOf(before.getAttachedTicketIds()), before.getId(), decision,
            AuditActor.displayNameFor(decidedBy), clock.instant()));
    }

    private void publish(AiSuggestionDecided decided) {
        unitOfWork.afterCommit(() -> events.publishEvent(decided));
    }

    @Nullable
    private static String ticketOf(List<String> attachedTicketIds) {
        return attachedTicketIds.isEmpty() ? null : attachedTicketIds.getFirst();
    }
}
