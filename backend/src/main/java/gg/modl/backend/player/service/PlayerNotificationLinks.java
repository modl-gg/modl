package gg.modl.backend.player.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.repository.PlayerNotification;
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
        return forDelivery(notification.payload()).withTarget(notification.id(), targetPlayerUuid);
    }

    public PlayerNotificationView forDelivery(Map<String, Object> payload) {
        PlayerNotificationView stored = PlayerNotificationView.fromPayload(payload);
        Map<String, Object> data = stored.data();
        if (data == null || !(data.get(TICKET_PATH) instanceof String path) || !path.startsWith("/")) {
            return stored;
        }
        Map<String, Object> resolved = new LinkedHashMap<>(data);
        resolved.remove(TICKET_PATH);
        resolved.put(TICKET_URL, publicUrls.absolute(path));
        return stored.withData(resolved);
    }
}
