package gg.modl.backend.punishment.service;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import java.util.Optional;
import java.util.UUID;

public final class OwnedPunishments {
    private OwnedPunishments() {
    }

    static Optional<PunishmentRecord> find(PunishmentRepository repository, String playerUuid, String punishmentId) {
        String owner = UuidUtils.normalize(playerUuid);
        return repository.findById(punishmentId).filter(found -> found.playerMinecraftUuid().equals(owner));
    }

    public static PunishmentRecord requireById(PunishmentRepository repository, String punishmentId) {
        return repository.findById(punishmentId)
            .orElseThrow(() -> new ResourceNotFoundException("Punishment not found"));
    }

    static PunishmentRecord require(PunishmentRepository repository, UUID playerUuid, String punishmentId) {
        return find(repository, playerUuid.toString(), punishmentId)
            .orElseThrow(() -> new ResourceNotFoundException("Punishment not found"));
    }
}
