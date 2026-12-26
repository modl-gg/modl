package gg.modl.backend.player.dto.response;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record SyncInForceView(
    String minecraftUuid,
    String username,
    @Nullable SimplePunishmentView ban,
    List<SimplePunishmentView> mutes
) {
}
