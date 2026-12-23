package gg.modl.backend.media.share;

import gg.modl.backend.media.MediaKind;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record MediaShare(
    String id,
    MediaKind kind,
    String mediaId,
    String tokenHash,
    String createdBy,
    Instant createdAt,
    @Nullable Instant expiresAt,
    @Nullable Instant revokedAt,
    long viewCount,
    @Nullable Instant lastViewedAt,
    @Nullable String derivedStorageKey,
    @Nullable String derivedSha256
) {
    public boolean opensAt(Instant now) {
        return revokedAt == null && (expiresAt == null || now.isBefore(expiresAt));
    }
}
