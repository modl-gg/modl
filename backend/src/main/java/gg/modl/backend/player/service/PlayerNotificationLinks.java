package gg.modl.backend.player.service;

import gg.modl.backend.instance.PublicUrls;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlayerNotificationLinks {
    public static final String TICKET_PATH = "ticketPath";
    static final String TICKET_URL = "ticketUrl";
    private static final String DATA = "data";

    private final PublicUrls publicUrls;

    public Map<String, Object> forDelivery(Map<String, Object> payload) {
        if (!(payload.get(DATA) instanceof Map<?, ?> data) || !(data.get(TICKET_PATH) instanceof String path)
            || !path.startsWith("/")) {
            return payload;
        }
        Map<String, Object> resolvedData = new LinkedHashMap<>();
        data.forEach((key, value) -> resolvedData.put(String.valueOf(key), value));
        resolvedData.remove(TICKET_PATH);
        resolvedData.put(TICKET_URL, publicUrls.absolute(path));
        Map<String, Object> resolved = new LinkedHashMap<>(payload);
        resolved.put(DATA, resolvedData);
        return resolved;
    }
}
