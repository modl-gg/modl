package gg.modl.backend.punishment.repository;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import org.jspecify.annotations.Nullable;

public record IssuerCount(PunishmentIssuerKind kind, @Nullable String issuerId, @Nullable String issuerName, long count) {
}
