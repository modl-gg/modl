package gg.modl.backend.player.sync;

import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record SyncInForceView(
    String minecraftUuid,
    String username,
    @Nullable SimplePunishmentView ban,
    List<SimplePunishmentView> mutes
) {
}
