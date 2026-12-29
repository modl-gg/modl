package gg.modl.backend.player.address;

public record LinkedAccountResponse(
    String minecraftUuid,
    String username,
    int activeBans,
    int activeMutes
) {
}
