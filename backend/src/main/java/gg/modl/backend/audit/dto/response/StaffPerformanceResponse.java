package gg.modl.backend.audit.dto.response;

public record StaffPerformanceResponse(
    String id,
    String username,
    String role,
    int totalActions,
    int ticketResponses,
    int punishmentsIssued
) {
}
