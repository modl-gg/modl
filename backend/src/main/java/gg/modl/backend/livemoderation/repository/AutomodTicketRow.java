package gg.modl.backend.livemoderation.repository;

import java.time.Instant;

public record AutomodTicketRow(String ticketId, String playerId, String outcomeTarget, Instant openedAt, Instant lastEpisodeAt,
                               int episodeCount, int droppedEpisodes) {
}
