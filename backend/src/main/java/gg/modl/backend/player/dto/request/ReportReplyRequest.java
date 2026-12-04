package gg.modl.backend.player.dto.request;

import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReportReplyRequest(
    @NotBlank @Size(max = RequestValidationLimits.ID_MAX_LENGTH) String ticketId,
    @NotNull @Valid AddReplyRequest reply
) {
    public boolean repliesTo(String candidateTicketId) {
        return ticketId.equals(candidateTicketId);
    }
}
