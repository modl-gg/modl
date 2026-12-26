package gg.modl.backend.player.dto.response;

public record PlayerSearchResult(
    String uuid,
    String username,
    String status,
    boolean isOnline
) {
}
