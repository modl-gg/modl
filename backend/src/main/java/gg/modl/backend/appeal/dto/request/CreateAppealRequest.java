package gg.modl.backend.appeal.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record CreateAppealRequest(
    String punishmentId,
    String playerUuid,
    @Nullable String email,
    @Nullable String reason,
    @Nullable String evidence,
    @Nullable Map<String, Object> additionalData,
    @Nullable List<Object> attachments,
    @Nullable Map<String, String> fieldLabels
) {
}
