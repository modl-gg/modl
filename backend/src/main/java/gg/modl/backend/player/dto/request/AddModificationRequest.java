package gg.modl.backend.player.dto.request;

import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record AddModificationRequest(
    @NotBlank @Size(max = RequestValidationLimits.PLAYER_MODIFICATION_TYPE_MAX_LENGTH) String type,
    @Nullable @Size(max = RequestValidationLimits.PLAYER_ISSUER_NAME_MAX_LENGTH) String issuerName,
    @Nullable @Size(max = RequestValidationLimits.PLAYER_ISSUER_ID_MAX_LENGTH) String issuerId,
    @Nullable @PositiveOrZero @Max(RequestValidationLimits.PUNISHMENT_DURATION_MAX_MS) Long effectiveDuration,
    @Nullable @Size(max = RequestValidationLimits.PLAYER_MODIFICATION_REASON_MAX_LENGTH) String reason,
    @Nullable @Size(max = RequestValidationLimits.ID_MAX_LENGTH) String appealTicketId,
    @Nullable @Valid AddReplyRequest appealReply
) {
    public AddModificationRequest(String type, @Nullable String issuerName, @Nullable String issuerId,
                                  @Nullable Long effectiveDuration, @Nullable String reason, @Nullable String appealTicketId) {
        this(type, issuerName, issuerId, effectiveDuration, reason, appealTicketId, null);
    }
}
