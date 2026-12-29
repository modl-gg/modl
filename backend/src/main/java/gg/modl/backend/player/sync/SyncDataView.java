package gg.modl.backend.player.sync;

import org.jspecify.annotations.Nullable;
import java.util.List;
import gg.modl.backend.player.notification.PlayerNotificationView;

public record SyncDataView(
    List<SyncPunishmentEntry> pendingPunishments,
    List<SyncPunishmentEntry> recentlyModifiedPunishments,
    List<PlayerNotificationView> playerNotifications,
    List<StaffNoticeView> staffNotifications,
    List<ActiveStaffMemberView> activeStaffMembers,
    @Nullable Long staffPermissionsUpdatedAt,
    @Nullable Long punishmentTypesUpdatedAt,
    @Nullable List<Staff2faVerificationView> staff2faVerifications,
    String panelUrl,
    List<SyncInForceView> inForce
) {
}
