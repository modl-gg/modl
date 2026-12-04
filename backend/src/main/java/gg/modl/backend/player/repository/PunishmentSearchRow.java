package gg.modl.backend.player.repository;

import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import org.jspecify.annotations.Nullable;
import java.time.Instant;

public record PunishmentSearchRow(
    String id,
    String playerUsername,
    int typeOrdinal,
    PunishmentIssuerKind issuerKind,
    @Nullable String issuerName,
    @Nullable String issuerId,
    @Nullable String reason,
    Instant issued,
    Instant activeUntil
) {
    public boolean isActiveAt(Instant now) {
        return !activeUntil.isBefore(now);
    }
}
