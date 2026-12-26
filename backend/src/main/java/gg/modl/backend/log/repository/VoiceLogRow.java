package gg.modl.backend.log.repository;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record VoiceLogRow(
    long id,
    String playerId,
    @Nullable String username,
    String serverName,
    VoiceLogKind kind,
    Instant startedAt,
    Instant endedAt,
    @Nullable String text,
    @Nullable String segmentClipId
) {
    public VoiceLogRow withoutClip() {
        return new VoiceLogRow(id, playerId, username, serverName, kind, startedAt, endedAt, text, null);
    }
}
