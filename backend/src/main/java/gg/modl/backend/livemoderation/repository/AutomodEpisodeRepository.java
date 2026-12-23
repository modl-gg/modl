package gg.modl.backend.livemoderation.repository;

import gg.modl.backend.ai.data.AIAnalysisResult;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface AutomodEpisodeRepository {
    Optional<AutomodTicketRow> findOpenTicket(String playerId, String outcomeTarget);

    Optional<AutomodTicketRow> findTicket(String ticketId);

    Set<String> findAutomodTicketIds(Collection<String> ticketIds);

    int countTicketsOpenedSince(Instant since);

    void insertTicket(AutomodTicketRow ticket);

    boolean admitEpisode(String ticketId, int maxEpisodes, Instant at);

    void insertEpisode(AutomodEpisodeRow episode);

    List<AutomodEpisodeRow> findByTicket(String ticketId);

    Optional<AutomodEpisodeRow> findEpisode(String episodeId);

    Optional<AutomodEpisodeRow> findByPunishment(String punishmentId);

    boolean decide(String episodeId, EpisodeDecision decision, @Nullable String decidedBy, Instant decidedAt,
                   @Nullable String punishmentId);

    void updateVerdict(String episodeId, AIAnalysisResult verdict);

    int markUnreviewedWithoutAction(String ticketId, Instant at);

    List<String> findIdleOpenTickets(Instant lastEpisodeBefore, int limit);

    List<String> findClosedTicketsWithPendingEpisodesWithoutAction(int limit);
}
