package gg.modl.backend.player.service;

import java.time.Instant;
import java.util.List;

public record StoredChatLine(
    long chatLogId,
    String playerId,
    String minecraftUuid,
    String username,
    String serverName,
    String text,
    Instant sentAt,
    boolean blocked,
    List<String> ruleHits
) {
    public StoredChatLine {
        ruleHits = List.copyOf(ruleHits);
    }
}
