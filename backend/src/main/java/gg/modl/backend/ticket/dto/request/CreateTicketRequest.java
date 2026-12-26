package gg.modl.backend.ticket.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Map;

public record CreateTicketRequest(
    String type,
    @Nullable String subject,
    @Nullable String description,
    @Nullable String creatorUuid,
    @Nullable String creatorName,
    @Nullable String creatorEmail,
    @Nullable String reportedPlayerUuid,
    @Nullable String reportedPlayerName,
    @Nullable Map<String, Object> formData,
    @Nullable List<Object> attachments,
    @Nullable List<String> tags,
    @Nullable String priority,
    @Nullable String creatorIdentifier,
    @Nullable Boolean emailAuthEnabled,
    @Nullable Map<String, String> fieldLabels
) {
}
