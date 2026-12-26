package gg.modl.backend.ticket.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record SubmitTicketFormRequest(
    String subject,
    @Nullable String creatorEmail,
    @Nullable Map<String, Object> formData,
    @Nullable List<Object> attachments,
    @Nullable String creatorIdentifier,
    @Nullable Map<String, String> fieldLabels,
    @Nullable Boolean emailAuthEnabled
) {
}
