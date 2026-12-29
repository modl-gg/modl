package gg.modl.backend.punishment.repository;

import gg.modl.backend.punishment.data.Punishment;

public record PunishmentRecord(
    String playerId,
    String playerMinecraftUuid,
    String playerUsername,
    Punishment punishment,
    int version
) {
}
