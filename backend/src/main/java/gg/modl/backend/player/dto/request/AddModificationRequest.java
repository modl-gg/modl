package gg.modl.backend.player.dto.request;

import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import org.jspecify.annotations.Nullable;

public record AddModificationRequest(
    PunishmentModificationType type,
    @Nullable String issuerName,
    @Nullable String issuerId,
    @Nullable Long effectiveDuration,
    @Nullable String reason,
    @Nullable String appealTicketId,
    @Nullable AddReplyRequest appealReply
) {
    public AddModificationRequest(PunishmentModificationType type, @Nullable String issuerName, @Nullable String issuerId,
                                  @Nullable Long effectiveDuration, @Nullable String reason, @Nullable String appealTicketId) {
        this(type, issuerName, issuerId, effectiveDuration, reason, appealTicketId, null);
    }
}
