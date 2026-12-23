package gg.modl.backend.media.upload;

import java.time.Instant;

public record MediaUploadClaim(String mediaId, Instant leaseExpiresAt) {
}
