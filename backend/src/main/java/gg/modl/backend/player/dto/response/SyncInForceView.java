package gg.modl.backend.player.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record SyncInForceView(
    String minecraftUuid,
    String username,
    @Nullable SimplePunishmentView ban,
    @Nullable SimplePunishmentView mute,
    @Nullable SimplePunishmentView voiceMute,
    @JsonIgnore List<SimplePunishmentView> mutes
) {
}
