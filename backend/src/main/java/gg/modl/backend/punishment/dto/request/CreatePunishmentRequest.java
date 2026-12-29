package gg.modl.backend.punishment.dto.request;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record CreatePunishmentRequest(
    @Nullable String issuerName,
    @Nullable String issuerId,
    PunishmentIssuerKind issuerKind,
    Integer typeOrdinal,
    @Nullable List<CreateNoteRequest> notes,
    @Nullable List<CreateEvidenceRequest> evidence,
    @Nullable List<String> attachedTicketIds,
    @Nullable String severity,
    @Nullable String status,
    @Nullable Map<String, Object> data,
    @Nullable String reason,
    @Nullable Long duration
) {
}
