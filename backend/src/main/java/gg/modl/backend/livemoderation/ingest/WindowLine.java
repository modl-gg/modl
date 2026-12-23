package gg.modl.backend.livemoderation.ingest;

import java.time.Instant;

public record WindowLine(long chatLogId, String playerId, String username, String text, Instant sentAt) {
}
