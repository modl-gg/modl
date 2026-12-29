package gg.modl.backend.player.notification;

import gg.modl.backend.database.expiry.ExpiringRows;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PlayerNotificationRetentionConfiguration {
    @Bean
    ExpiringRows expiringPlayerNotifications(NotificationExpiry notificationExpiry) {
        return PlayerNotificationRows.expiring(notificationExpiry);
    }
}
