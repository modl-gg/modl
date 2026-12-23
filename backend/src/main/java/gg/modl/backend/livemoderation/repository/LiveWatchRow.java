package gg.modl.backend.livemoderation.repository;

import java.time.Instant;

public record LiveWatchRow(String playerId, String minecraftUuid, String reason, String addedBy, Instant addedAt, Instant expiresAt) {
}
