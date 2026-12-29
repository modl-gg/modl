package gg.modl.backend.punishment.dto.response;

public record LinkedBanView(
    String punishmentId,
    String playerUuid,
    String playerName,
    boolean active
) {
}
