package gg.modl.backend.punishment.dto.response;

import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.Map;

public record PunishmentModificationView(
    String id,
    String type,
    Instant date,
    String issuerName,
    String reason,
    @Nullable Long effectiveDuration,
    @Nullable Map<String, Object> data,
    @Nullable String issuerId,
    @Nullable String appealTicketId
) {
}
