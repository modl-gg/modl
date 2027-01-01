package gg.modl.backend.ticket.dto.request;

import gg.modl.backend.ticket.data.TicketAuthor;
import org.jspecify.annotations.Nullable;
import java.util.List;

public record AddReplyRequest(
    TicketAuthor author,
    String content,
    @Nullable List<Object> attachments,
    @Nullable String action,
    @Nullable String id
) {
    public AddReplyRequest withId(String replyId) {
        return new AddReplyRequest(author, content, attachments, action, replyId);
    }
}
