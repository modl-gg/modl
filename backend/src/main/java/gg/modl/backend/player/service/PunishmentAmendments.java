package gg.modl.backend.player.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.data.punishment.PunishmentNote;
import gg.modl.backend.player.data.punishment.PunishmentStatus;
import gg.modl.backend.player.repository.PunishmentPatch;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PunishmentAmendments {
    private final PunishmentRepository punishmentRepository;
    private final UnitOfWork unitOfWork;
    private final PunishmentPromotion promotion;
    private final ApplicationEventPublisher events;

    void append(PunishmentRecord target, PunishmentModification modification, PunishmentPatch patch, List<PunishmentNote> notes) {
        Punishment before = target.punishment();
        punishmentRepository.appendModification(before.getId(), target.version(), modification, patch, notes);
        if (!before.awaitsConfirmation()) {
            return;
        }
        JudgementOutcome.of(PunishmentModificationType.fromName(modification.type())).ifPresent(outcome -> {
            AutomatedJudgementDecided decided = new AutomatedJudgementDecided(before.getId(), firstTicket(before), outcome,
                modification.issuerId(), modification.issuerName(), modification.date());
            unitOfWork.afterCommit(() -> events.publishEvent(decided));
        });
    }

    PunishmentRecord systemPardon(Server server, PunishmentRecord target, String reason, Instant now) {
        PunishmentModification modification = PunishmentEntries.modification(PunishmentModificationType.SYSTEM_PARDON,
            now, PunishmentEntries.SYSTEM_ISSUER, null, reason, null);
        append(target, modification, PunishmentPatch.builder().status(PunishmentStatus.PARDONED).build(),
            List.of(PunishmentEntries.systemNote(reason, now)));
        promotion.promoteAfterCommit(server, target.playerId());
        return OwnedPunishments.requireById(punishmentRepository, target.punishment().getId());
    }

    @Nullable
    private static String firstTicket(Punishment punishment) {
        List<String> tickets = punishment.getAttachedTicketIds();
        return tickets.isEmpty() ? null : tickets.getFirst();
    }
}
