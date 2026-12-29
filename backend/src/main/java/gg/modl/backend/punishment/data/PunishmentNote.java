package gg.modl.backend.punishment.data;

import org.jspecify.annotations.Nullable;
import java.time.Instant;

public record PunishmentNote(
    String id,
    String text,
    Instant date,
    @Nullable String issuerName,
    @Nullable String issuerId
) {
}
