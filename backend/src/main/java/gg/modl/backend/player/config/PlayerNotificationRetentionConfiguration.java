package gg.modl.backend.player.config;

import gg.modl.backend.database.ExpiringRows;
import gg.modl.backend.player.repository.PlayerNotificationRows;
import gg.modl.backend.ticket.config.NotificationExpiry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PlayerNotificationRetentionConfiguration {
    @Bean
    ExpiringRows expiringPlayerNotifications(NotificationExpiry notificationExpiry) {
        return PlayerNotificationRows.expiring(notificationExpiry);
    }
}
