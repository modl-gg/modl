package gg.modl.backend.player.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.PlayerNotification;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlayerNotificationLinks {
    public static final String TICKET_PATH = "ticketPath";
    static final String TICKET_URL = "ticketUrl";

    private final PublicUrls publicUrls;

    public PlayerNotificationView forDelivery(PlayerNotification notification, String targetPlayerUuid) {
        return new PlayerNotificationView(notification.id(), notification.type(), notification.message(),
            notification.createdAt().toEpochMilli(), targetPlayerUuid, withTicketUrl(notification.data()));
    }

    private Map<String, Object> withTicketUrl(Map<String, Object> data) {
        if (!(data.get(TICKET_PATH) instanceof String path) || !path.startsWith("/")) {
            return data;
        }
        Map<String, Object> resolved = new LinkedHashMap<>(data);
        resolved.remove(TICKET_PATH);
        resolved.put(TICKET_URL, publicUrls.absolute(path));
        return resolved;
    }
}
