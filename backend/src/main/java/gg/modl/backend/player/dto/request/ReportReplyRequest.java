package gg.modl.backend.player.dto.request;

import gg.modl.backend.ticket.dto.request.AddReplyRequest;

public record ReportReplyRequest(String ticketId, AddReplyRequest reply) {
    public boolean repliesTo(String candidateTicketId) {
        return ticketId.equals(candidateTicketId);
    }
}
