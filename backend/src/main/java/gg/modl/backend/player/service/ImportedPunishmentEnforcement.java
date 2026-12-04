package gg.modl.backend.player.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.repository.ImportedPunishment;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ImportedPunishmentEnforcement {
    private final UnitOfWork unitOfWork;
    private final PlayerRepository playerRepository;
    private final PunishmentRepository punishmentRepository;
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentRealtimePublisher realtimePublisher;

    public void enforceAfterCommit(Server server, List<ImportedPunishment> imported) {
        if (imported.isEmpty()) {
            return;
        }
        List<ImportedPunishment> committed = List.copyOf(imported);
        unitOfWork.afterCommit(() -> enforceOnOnlinePlayers(server, committed));
    }

    private void enforceOnOnlinePlayers(Server server, List<ImportedPunishment> imported) {
        Set<String> online = playerRepository.findOnlineUuids(null);
        List<String> ofOnlinePlayers = imported.stream()
            .filter(punishment -> online.contains(punishment.minecraftUuid()))
            .map(ImportedPunishment::punishmentId)
            .toList();
        if (ofOnlinePlayers.isEmpty()) {
            return;
        }
        realtimePublisher.punishmentsTookEffect(server, punishmentRepository.findByIds(ofOnlinePlayers).stream()
            .filter(record -> inForce(record.punishment()))
            .toList());
    }

    private boolean inForce(Punishment punishment) {
        return statusCalculator.getEffectiveCategory(punishment).isEnforced()
            && statusCalculator.isPunishmentActive(punishment);
    }
}
