package gg.modl.backend.player.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.LinkedHashMap;
import java.util.Map;

public record PlayerNotificationView(
    String id,
    String type,
    String message,
    long timestamp,
    String targetPlayerUuid,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, Object> data
) {
    public Map<String, Object> asMap() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", id);
        fields.put("type", type);
        fields.put("message", message);
        fields.put("timestamp", timestamp);
        fields.put("targetPlayerUuid", targetPlayerUuid);
        if (!data.isEmpty()) {
            fields.put("data", data);
        }
        return fields;
    }
}
