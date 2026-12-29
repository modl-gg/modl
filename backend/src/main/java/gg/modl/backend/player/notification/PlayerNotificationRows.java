package gg.modl.backend.player.notification;

import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTIFICATIONS;

import gg.modl.backend.database.expiry.ExpiringRows;

public final class PlayerNotificationRows {
    private PlayerNotificationRows() {
    }

    public static ExpiringRows expiring(NotificationExpiry notificationExpiry) {
        return ExpiringRows.keptFor(PLAYER_NOTIFICATIONS, PLAYER_NOTIFICATIONS.CREATED_AT, notificationExpiry::lifetime);
    }
}
