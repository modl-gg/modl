package gg.modl.backend.punishment.dto.request;

import org.jspecify.annotations.Nullable;

public record CreateEvidenceRequest(
    String text,
    @Nullable String type,
    @Nullable String fileUrl,
    @Nullable String fileName,
    @Nullable String fileType,
    @Nullable Long fileSize
) {
}
