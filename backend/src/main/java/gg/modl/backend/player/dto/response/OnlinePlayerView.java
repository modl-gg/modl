package gg.modl.backend.player.dto.response;

import org.jspecify.annotations.Nullable;
import java.time.Instant;

public record OnlinePlayerView(String uuid, String username, @Nullable Instant joinedAt, long totalPlaytimeMs) {
}
