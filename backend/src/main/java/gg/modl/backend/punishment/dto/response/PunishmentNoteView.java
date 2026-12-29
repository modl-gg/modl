package gg.modl.backend.punishment.dto.response;

import org.jspecify.annotations.Nullable;
import java.time.Instant;

public record PunishmentNoteView(
    String id,
    String text,
    String issuerName,
    Instant date,
    @Nullable String issuerId
) {
}
