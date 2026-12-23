package gg.modl.backend.media.access;

import java.time.Instant;

public record MediaAccessCursor(Instant accessedAt, String id) {
}
