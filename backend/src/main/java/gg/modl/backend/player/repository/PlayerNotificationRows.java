package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTIFICATIONS;

import gg.modl.backend.database.ExpiringRows;
import gg.modl.backend.ticket.config.NotificationExpiry;

public final class PlayerNotificationRows {
    private PlayerNotificationRows() {
    }

    public static ExpiringRows expiring(NotificationExpiry notificationExpiry) {
        return ExpiringRows.keptFor(PLAYER_NOTIFICATIONS, PLAYER_NOTIFICATIONS.CREATED_AT, notificationExpiry::lifetime);
    }
}
