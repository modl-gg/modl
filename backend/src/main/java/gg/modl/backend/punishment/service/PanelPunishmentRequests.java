package gg.modl.backend.punishment.service;

import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import org.jspecify.annotations.Nullable;

final class PanelPunishmentRequests {
    private PanelPunishmentRequests() {
    }

    static CreatePunishmentRequest issuedBy(PunishmentIssuer issuer, @Nullable PunishmentType type,
                                            CreatePunishmentRequest request) {
        return new CreatePunishmentRequest(
            issuer.name(),
            issuer.id(),
            issuer.kind(),
            request.typeOrdinal(),
            request.notes(),
            request.evidence(),
            request.attachedTicketIds(),
            severity(type, request),
            request.status(),
            request.data(),
            request.reason(),
            request.duration());
    }

    @Nullable
    private static String severity(@Nullable PunishmentType type, CreatePunishmentRequest request) {
        if (request.severity() != null || type == null || PunishmentTerms.of(request, type).duration() != null) {
            return request.severity();
        }
        return type.isSingleSeverityPunishment() && OffenseLevels.escalates(type) ? PunishmentSeverities.SINGLE : null;
    }
}
