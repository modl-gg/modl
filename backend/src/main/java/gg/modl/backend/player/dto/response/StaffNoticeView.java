package gg.modl.backend.player.dto.response;

import gg.modl.backend.player.service.StaffNoticeType;
import org.jspecify.annotations.Nullable;
import java.util.Map;

public record StaffNoticeView(
    String id,
    StaffNoticeType type,
    String message,
    long timestamp,
    @Nullable Map<String, Object> data
) {
}
