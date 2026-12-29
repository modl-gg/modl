package gg.modl.backend.player.notification;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record PlayerNotification(String id, String type, String message, Map<String, Object> data, Instant createdAt) {
    public static final String GENERIC_TYPE = PlayerNotificationType.NOTICE.name();

    public PlayerNotification {
        requireText(id, "id");
        requireText(type, "type");
        requireText(message, "message");
        data = Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }

    private static void requireText(String value, String field) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("A player notification needs a " + field);
        }
    }
}
