package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.repository.VoiceExemptionRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceExemptionService {
    public static final String PLAYER_NOT_FOUND = "PLAYER_NOT_FOUND";

    private final VoiceExemptionRepository exemptions;
    private final AuditActors auditActors;
    private final PanelActionAuditor auditor;
    private final ApplicationEventPublisher events;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public boolean exempt(String playerUuid) {
        return unitOfWork.read(() -> exemptions.isExempt(playerUuid));
    }

    public boolean set(Server server, @Nullable String actorEmail, String playerUuid, boolean exempt, String reason) {
        String uuid = UuidUtils.normalize(playerUuid);
        String actor = auditActors.account(server, actorEmail).displayName();
        unitOfWork.write(() -> {
            if (!exemptions.setExempt(uuid, exempt, actor, clock.instant())) {
                throw new ResourceNotFoundException("Player not found", PLAYER_NOT_FOUND);
            }
            unitOfWork.afterCommit(() -> {
                auditor.recordModerationAction(server, actorEmail,
                    (exempt ? "Exempted " : "Removed the voice exemption of ") + uuid + " from voice capture: " + reason);
                events.publishEvent(new VoiceExemptionChangedEvent(uuid, exempt));
            });
        });
        return exempt;
    }
}
