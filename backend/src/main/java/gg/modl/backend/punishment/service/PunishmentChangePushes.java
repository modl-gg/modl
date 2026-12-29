package gg.modl.backend.punishment.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PunishmentChangePushes {
    private final UnitOfWork unitOfWork;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentRealtimePublisher realtimePublisher;

    public void modifiedAfterCommit(Server server, String punishmentId) {
        PunishmentRecord changed = OwnedPunishments.requireById(punishmentRepository, punishmentId);
        unitOfWork.afterCommit(() -> realtimePublisher.punishmentModified(server, changed));
    }

    public void detailsChangedAfterCommit(Server server, String punishmentId) {
        PunishmentRecord changed = OwnedPunishments.requireById(punishmentRepository, punishmentId);
        unitOfWork.afterCommit(() -> realtimePublisher.punishmentDetailsChanged(server, changed));
    }

    public void pardonedAfterCommit(Server server, PunishmentRecord pardoned) {
        unitOfWork.afterCommit(() -> realtimePublisher.punishmentPardoned(server, pardoned));
    }

    public void pardonedAfterCommit(Server server, List<PunishmentRecord> pardoned) {
        unitOfWork.afterCommit(() -> realtimePublisher.punishmentsPardoned(server, pardoned));
    }
}
