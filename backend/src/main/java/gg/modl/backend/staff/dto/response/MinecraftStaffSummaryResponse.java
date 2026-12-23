package gg.modl.backend.staff.dto.response;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

public record MinecraftStaffSummaryResponse(
    String id,
    String username,
    String role,
    boolean superAdmin,
    @Nullable String minecraftUuid,
    @Nullable String minecraftUsername,
    @Nullable Instant lastSeen,
    long totalPlaytimeMs,
    @Nullable String lastServer,
    int punishmentsIssuedCount,
    Instant createdAt,
    Instant updatedAt
) {
}
