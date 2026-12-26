package gg.modl.backend.player.service;

import gg.modl.backend.database.GeneratedIdInsert;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentDataView;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.backend.webhook.WebhookPublisher;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PunishmentIssuing {
    private final UnitOfWork unitOfWork;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentRealtimePublisher realtimePublisher;
    private final LogService logService;
    private final WebhookPublisher webhookPublisher;

    PunishmentRecord insert(String playerId, Punishment punishment, ResolvedCategory category) {
        String punishmentId = GeneratedIdInsert.insert(
            IdGenerator::generateShortId,
            id -> {
                punishment.setId(id);
                return punishmentRepository.insertIfAbsent(playerId, punishment, category);
            },
            GeneratedIdInsert.DEFAULT_ATTEMPTS);
        return OwnedPunishments.requireById(punishmentRepository, punishmentId);
    }

    void announce(Server server, PunishmentRecord issued, boolean waitsBehindAnother) {
        unitOfWork.afterCommit(() -> {
            if (waitsBehindAnother) {
                realtimePublisher.punishmentQueued(server, issued);
            } else {
                realtimePublisher.punishmentIssued(server, issued);
            }
        });
    }

    void recordInLogs(Server server, PunishmentRecord issued, String issuerName, List<String> ticketIds) {
        Punishment punishment = issued.punishment();
        PunishmentDataView stored = punishment.data();
        String typeName = punishmentTypeService.getPunishmentTypeName(server, punishment.getTypeOrdinal());
        Map<String, String> webhookVariables = Map.of(
            "id", punishment.getId(),
            "playerName", issued.playerUsername(),
            "playerUuid", issued.playerMinecraftUuid(),
            "type", typeName,
            "severity", Objects.requireNonNullElse(stored.severity(), ""),
            "reason", Objects.requireNonNullElse(stored.reason(), ""),
            "duration", webhookDuration(punishment),
            "issuer", issuerName,
            "ticketId", String.join(", ", ticketIds)
        );
        logService.recordModerationAction(server, AuditActor.named(issuerName), typeName + " issued for " + issued.playerUsername());
        unitOfWork.afterCommit(() -> webhookPublisher.publish(WebhookEvent.NEW_PUNISHMENTS, webhookVariables));
    }

    private static String webhookDuration(Punishment punishment) {
        if (!punishment.enforcementCategory().isEnforced()) {
            return "";
        }
        Long duration = punishment.data().duration();
        return PunishmentMapper.formatDuration(Objects.requireNonNullElse(duration, 0L), duration == null);
    }
}
