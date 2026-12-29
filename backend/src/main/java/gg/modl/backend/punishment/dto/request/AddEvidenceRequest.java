package gg.modl.backend.punishment.dto.request;

import org.jspecify.annotations.Nullable;

public record AddEvidenceRequest(
    @Nullable String text,
    String type,
    @Nullable String issuerName,
    @Nullable String issuerId,
    @Nullable String url,
    @Nullable String fileName,
    @Nullable String fileType,
    @Nullable Long fileSize
) {
}
