package gg.modl.backend.player.dto.response;

public record LinkedAccountResponse(
    String minecraftUuid,
    String username,
    int activeBans,
    int activeMutes
) {
}
