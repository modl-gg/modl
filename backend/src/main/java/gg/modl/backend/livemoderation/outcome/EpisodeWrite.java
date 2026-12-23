package gg.modl.backend.livemoderation.outcome;

import org.jspecify.annotations.Nullable;

public record EpisodeWrite(Result result, @Nullable String ticketId, @Nullable String episodeId, @Nullable String punishmentId,
                           boolean ticketCreated) {
    public static EpisodeWrite refused(Result result) {
        return new EpisodeWrite(result, null, null, null, false);
    }

    public enum Result {
        WRITTEN,
        TICKET_LIMIT,
        EPISODE_LIMIT
    }
}
