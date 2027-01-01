package gg.modl.backend.ticket.dto.request;

import gg.modl.backend.ticket.data.TicketAuthor;
import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record UpdateTicketRequest(
    @Nullable String status,
    @Nullable Boolean locked,
    @Nullable AddReplyRequest newReply,
    @Nullable AddNoteRequest newNote,
    @Nullable Map<String, Object> data,
    @Nullable Boolean hidden,
    @Nullable List<String> assignedTo,
    TicketAuthor author
) {
    public static UpdateTicketRequest replying(AddReplyRequest reply) {
        return new UpdateTicketRequest(null, null, reply, null, null, null, null, reply.author());
    }
}
