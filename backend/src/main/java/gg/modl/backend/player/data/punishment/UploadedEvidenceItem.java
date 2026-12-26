package gg.modl.backend.player.data.punishment;

import org.jspecify.annotations.Nullable;

public record UploadedEvidenceItem(String url, String fileName, @Nullable String fileType, Long fileSize) {
}
