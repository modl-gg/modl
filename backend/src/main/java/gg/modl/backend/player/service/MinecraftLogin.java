package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.util.IpAddresses;
import gg.modl.backend.player.repository.PlayerColumns;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MinecraftLogin(
    UUID playerUuid,
    String username,
    @Nullable String ip,
    @Nullable String skinHash,
    @Nullable String serverName
) {
    public static MinecraftLogin of(UUID playerUuid, String username, @Nullable String reportedIp,
                                    @Nullable String skinHash, @Nullable String serverName) {
        return new MinecraftLogin(playerUuid, PlayerColumns.storedUsername(username), IpAddresses.literalOrNull(reportedIp),
            PlayerColumns.storedSkinHash(skinHash), serverName);
    }
}
