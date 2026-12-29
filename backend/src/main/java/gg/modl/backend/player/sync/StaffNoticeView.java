package gg.modl.backend.player.sync;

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
