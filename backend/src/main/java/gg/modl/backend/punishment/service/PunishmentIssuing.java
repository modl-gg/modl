package gg.modl.backend.punishment.service;

import gg.modl.backend.database.GeneratedIdInsert;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentDataView;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.PunishmentDefaultSettingsService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.PunishmentMapper;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.backend.webhook.WebhookPublisher;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PunishmentIssuing {
    private final UnitOfWork unitOfWork;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentDefaultSettingsService punishmentDefaults;
    private final PunishmentRealtimePublisher realtimePublisher;
    private final LogService logService;
    private final WebhookPublisher webhookPublisher;

    PunishmentRecord insert(Server server, String playerId, Punishment punishment, ResolvedCategory category) {
        PunishmentDataView data = punishment.data();
        if (!data.decidesSilence()) {
            data.setSilent(startsSilent(server, punishment.getTypeOrdinal()));
        }
        String punishmentId = GeneratedIdInsert.insert(
            IdGenerator::generateShortId,
            id -> {
                punishment.setId(id);
                return punishmentRepository.insertIfAbsent(playerId, punishment, category);
            },
            GeneratedIdInsert.DEFAULT_ATTEMPTS);
        return OwnedPunishments.requireById(punishmentRepository, punishmentId);
    }

    private boolean startsSilent(Server server, int typeOrdinal) {
        return punishmentTypeService.getPunishmentTypeByOrdinal(server, typeOrdinal)
            .map(punishmentDefaults::startsSilent)
            .orElseGet(punishmentDefaults::silentByDefault);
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
