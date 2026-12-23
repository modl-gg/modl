package gg.modl.backend.log.repository;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record ChatLogRow(
    long id,
    String playerId,
    @Nullable String username,
    String message,
    String serverName,
    Instant sentAt,
    boolean blocked,
    List<String> ruleHits
) {
    public ChatLogRow {
        ruleHits = ruleHits == null ? List.of() : List.copyOf(ruleHits);
    }

    public ChatLogRow(long id, String playerId, @Nullable String username, String message, String serverName, Instant sentAt) {
        this(id, playerId, username, message, serverName, sentAt, false, List.of());
    }
}
