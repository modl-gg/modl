package gg.modl.backend.player.dto.response;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record OnlinePlayersResult(List<OnlinePlayerView> players, @Nullable String nextCursor) {
}
