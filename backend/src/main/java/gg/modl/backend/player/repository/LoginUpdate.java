package gg.modl.backend.player.repository;

import org.jspecify.annotations.Nullable;
import java.time.Instant;
import gg.modl.backend.player.address.IpGeo;

public record LoginUpdate(
    String minecraftUuid,
    String username,
    @Nullable String ip,
    @Nullable IpGeo geo,
    @Nullable String serverName,
    @Nullable String skinHash,
    Instant loggedInAt,
    Presence presence
) {
}
