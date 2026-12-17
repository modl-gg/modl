package gg.modl.backend.player.dto.response;

import org.jspecify.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

public record PlayerNotificationView(
    @Nullable String id,
    @Nullable String type,
    @Nullable String message,
    @Nullable Long timestamp,
    @Nullable String targetPlayerUuid,
    @Nullable Map<String, Object> data
) {
    public static PlayerNotificationView fromPayload(Map<String, Object> payload) {
        return new PlayerNotificationView(
            text(payload.get("id")),
            text(payload.get("type")),
            text(payload.get("message")),
            payload.get("timestamp") instanceof Number timestamp ? timestamp.longValue() : null,
            text(payload.get("targetPlayerUuid")),
            payload.get("data") instanceof Map<?, ?> data ? stringKeys(data) : null);
    }

    public PlayerNotificationView withData(@Nullable Map<String, Object> data) {
        return new PlayerNotificationView(id, type, message, timestamp, targetPlayerUuid, data);
    }

    public PlayerNotificationView withTarget(String id, String targetPlayerUuid) {
        return new PlayerNotificationView(id, type, message, timestamp, targetPlayerUuid, data);
    }

    public Map<String, Object> asMap() {
        Map<String, Object> fields = new LinkedHashMap<>();
        putIfPresent(fields, "id", id);
        putIfPresent(fields, "type", type);
        putIfPresent(fields, "message", message);
        putIfPresent(fields, "timestamp", timestamp);
        putIfPresent(fields, "targetPlayerUuid", targetPlayerUuid);
        putIfPresent(fields, "data", data);
        return fields;
    }

    private static @Nullable String text(@Nullable Object value) {
        return value instanceof String text ? text : null;
    }

    private static Map<String, Object> stringKeys(Map<?, ?> raw) {
        Map<String, Object> keyed = new LinkedHashMap<>();
        raw.forEach((key, value) -> keyed.put(String.valueOf(key), value));
        return keyed;
    }

    private static void putIfPresent(Map<String, Object> fields, String key, @Nullable Object value) {
        if (value != null) {
            fields.put(key, value);
        }
    }
}
