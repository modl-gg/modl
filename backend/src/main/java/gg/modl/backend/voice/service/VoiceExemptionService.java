package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.repository.VoiceExemptionRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceExemptionService {
    public static final String PLAYER_NOT_FOUND = "PLAYER_NOT_FOUND";

    private final VoiceExemptionRepository exemptions;
    private final AuditActors auditActors;
    private final PanelActionAuditor auditor;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PlayerPlacements placements;

    public boolean exempt(String playerUuid) {
        return unitOfWork.read(() -> exemptions.isExempt(playerUuid));
    }

    public Answer answerFor(MinecraftCredential credential, Collection<String> playerUuids) {
        String keyName = credential.keyName();
        Predicate<String> answerable = credential.isMemberOnly()
            ? uuid -> keyName != null && placements.placedOn(uuid, keyName)
            : uuid -> true;
        return answer(playerUuids, answerable);
    }

    Answer answer(Collection<String> playerUuids, Predicate<String> answerable) {
        List<String> asked = new ArrayList<>();
        List<String> unanswered = new ArrayList<>();
        for (String uuid : playerUuids) {
            (answerable.test(uuid) ? asked : unanswered).add(uuid);
        }
        return new Answer(exemptAmong(asked).stream().sorted().toList(), List.copyOf(unanswered));
    }

    public Set<String> exemptAmong(Collection<String> playerUuids) {
        if (playerUuids.isEmpty()) {
            return Set.of();
        }
        return unitOfWork.read(() -> exemptions.findExemptAmong(playerUuids));
    }

    public boolean set(Server server, @Nullable String actorEmail, String playerUuid, boolean exempt, String reason) {
        String uuid = UuidUtils.normalize(playerUuid);
        String actor = auditActors.account(server, actorEmail).displayName();
        unitOfWork.write(() -> {
            if (!exemptions.setExempt(uuid, exempt, actor, clock.instant())) {
                throw new ResourceNotFoundException("Player not found", PLAYER_NOT_FOUND);
            }
            unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                (exempt ? "Exempted " : "Removed the voice exemption of ") + uuid + " from voice capture: " + reason));
        });
        return exempt;
    }

    public record Answer(List<String> exempt, List<String> unanswered) {
    }
}
