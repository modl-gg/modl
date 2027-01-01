package gg.modl.backend.player.dto.response;

import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.UsernameEntry;
import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record PlayerDetailResponse(
    String id,
    String minecraftUuid,
    List<UsernameEntry> usernames,
    PlayerNotesPage notes,
    List<IPEntry> ipAddresses,
    PlayerPunishmentsPage punishments,
    int punishmentCount,
    int currentPunishmentCount,
    @Nullable Map<String, Object> data,
    String social,
    String gameplay,
    int socialPoints,
    int gameplayPoints,
    @Nullable IPEntry latestIPData,
    @Nullable String lastServer,
    double playtimeHours
) {
}
