package gg.modl.backend.punishment.dto.response;

import org.jspecify.annotations.Nullable;
import java.time.Instant;

public record PunishmentEvidenceView(
    @Nullable String text,
    @Nullable String url,
    String type,
    String uploadedBy,
    Instant uploadedAt,
    @Nullable String fileName,
    @Nullable String fileType,
    @Nullable Long fileSize,
    @Nullable String uploadedById
) {
    public PunishmentEvidenceView withUrl(String url) {
        return new PunishmentEvidenceView(text, url, type, uploadedBy, uploadedAt, fileName, fileType, fileSize,
            uploadedById);
    }
}
