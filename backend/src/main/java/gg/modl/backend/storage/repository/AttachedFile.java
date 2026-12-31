package gg.modl.backend.storage.repository;

import java.time.Instant;

public record AttachedFile(Instant createdAt, String key) {
}
