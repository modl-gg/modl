package gg.modl.backend.punishment.data;

import org.jspecify.annotations.Nullable;

public record UploadedEvidenceItem(String url, String fileName, @Nullable String fileType, Long fileSize) {
}
