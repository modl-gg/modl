package gg.modl.backend.ticket.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record AddReplyRequest(
    String name,
    String content,
    @Nullable List<Object> attachments,
    @Nullable String action,
    @Nullable String id
) {
}
