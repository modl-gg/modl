package gg.modl.backend.ticket.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record AddNoteRequest(
    String text,
    @Nullable List<Object> attachments
) {
}
