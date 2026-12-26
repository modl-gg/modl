package gg.modl.backend.player.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

public record PlayerNotificationView(
    String id,
    String type,
    String message,
    long timestamp,
    String targetPlayerUuid,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, Object> data
) {
}
