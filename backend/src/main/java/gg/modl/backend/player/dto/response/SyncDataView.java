package gg.modl.backend.player.dto.response;

import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record SyncDataView(
    List<SyncPunishmentEntry> pendingPunishments,
    List<SyncPunishmentEntry> recentlyStartedPunishments,
    List<SyncPunishmentEntry> recentlyModifiedPunishments,
    List<Map<String, Object>> playerNotifications,
    List<Map<String, Object>> staffNotifications,
    List<Map<String, Object>> activeStaffMembers,
    List<PendingStatWipeView> pendingStatWipes,
    @Nullable Long staffPermissionsUpdatedAt,
    @Nullable Long punishmentTypesUpdatedAt,
    @Nullable List<Map<String, Object>> staff2faVerifications,
    String panelUrl
) {
}
