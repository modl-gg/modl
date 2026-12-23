package gg.modl.backend.livemoderation.watch;

import java.time.Instant;

public record WatchEntry(String minecraftUuid, String username, String reason, String addedBy, Instant expiresAt) {
}
