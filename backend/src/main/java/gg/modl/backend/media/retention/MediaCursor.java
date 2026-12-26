package gg.modl.backend.media.retention;

import java.time.Instant;

public record MediaCursor(Instant createdAt, String id) {
}
