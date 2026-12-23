package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.AUTOMOD_EPISODES;
import static gg.modl.backend.database.jooq.Tables.AUTOMOD_TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.data.StoredAnalysis;
import gg.modl.backend.database.ColumnLookups;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.UnitFrame;
import gg.modl.backend.database.jooq.tables.records.AutomodEpisodesRecord;
import gg.modl.backend.database.jooq.tables.records.AutomodTicketsRecord;
import gg.modl.backend.ticket.data.TicketStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;

@Repository
@RequiredArgsConstructor
public class JooqAutomodEpisodeRepository implements AutomodEpisodeRepository {
    private static final JsonColumns JSON = new JsonColumns();
    private static final TypeReference<List<EpisodeEvidence>> EVIDENCE = new TypeReference<>() {
    };

    private final DSLContext dsl;

    @Override
    public Optional<AutomodTicketRow> findOpenTicket(String playerId, String outcomeTarget) {
        if (!TextLimits.canMatch(AUTOMOD_TICKETS.PLAYER_ID, playerId) || !TextLimits.canMatch(AUTOMOD_TICKETS.OUTCOME_TARGET, outcomeTarget)) {
            return Optional.empty();
        }
        return dsl.select(AUTOMOD_TICKETS.fields())
            .from(AUTOMOD_TICKETS)
            .join(TICKETS).on(TICKETS.ID.eq(AUTOMOD_TICKETS.TICKET_ID))
            .where(ColumnLookups.matches(AUTOMOD_TICKETS.PLAYER_ID, playerId))
            .and(ColumnLookups.matches(AUTOMOD_TICKETS.OUTCOME_TARGET, outcomeTarget))
            .and(TICKETS.STATUS.ne(TicketStatus.CLOSED.getId()))
            .orderBy(AUTOMOD_TICKETS.OPENED_AT.desc(), AUTOMOD_TICKETS.TICKET_ID.desc())
            .limit(1)
            .fetchOptional(JooqAutomodEpisodeRepository::toTicket);
    }

    @Override
    public Optional<AutomodTicketRow> findTicket(String ticketId) {
        if (!TextLimits.canMatch(AUTOMOD_TICKETS.TICKET_ID, ticketId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(AUTOMOD_TICKETS)
            .where(ColumnLookups.matches(AUTOMOD_TICKETS.TICKET_ID, ticketId))
            .fetchOptional(JooqAutomodEpisodeRepository::toTicket);
    }

    @Override
    public Set<String> findAutomodTicketIds(Collection<String> ticketIds) {
        List<String> matchable = ticketIds.stream().filter(id -> TextLimits.canMatch(AUTOMOD_TICKETS.TICKET_ID, id)).toList();
        return Set.copyOf(InClauseChunks.collect(matchable, chunk -> dsl.select(AUTOMOD_TICKETS.TICKET_ID)
            .from(AUTOMOD_TICKETS)
            .where(AUTOMOD_TICKETS.TICKET_ID.in(chunk))
            .fetch(AUTOMOD_TICKETS.TICKET_ID)));
    }

    @Override
    public int countTicketsOpenedSince(Instant since) {
        return dsl.fetchCount(AUTOMOD_TICKETS, AUTOMOD_TICKETS.OPENED_AT.ge(since));
    }

    @Override
    public void insertTicket(AutomodTicketRow ticket) {
        UnitFrame.requireWrite();
        AutomodTicketsRecord row = new AutomodTicketsRecord();
        row.setTicketId(TextLimits.require(AUTOMOD_TICKETS.TICKET_ID, ticket.ticketId()));
        row.setPlayerId(TextLimits.require(AUTOMOD_TICKETS.PLAYER_ID, ticket.playerId()));
        row.setOutcomeTarget(TextLimits.require(AUTOMOD_TICKETS.OUTCOME_TARGET, ticket.outcomeTarget()));
        row.setOpenedAt(ticket.openedAt());
        row.setLastEpisodeAt(ticket.lastEpisodeAt());
        row.setEpisodeCount(ticket.episodeCount());
        row.setDroppedEpisodes(ticket.droppedEpisodes());
        dsl.insertInto(AUTOMOD_TICKETS).set(row).execute();
    }

    @Override
    public boolean admitEpisode(String ticketId, int maxEpisodes, Instant at) {
        UnitFrame.requireWrite();
        int admitted = dsl.update(AUTOMOD_TICKETS)
            .set(AUTOMOD_TICKETS.EPISODE_COUNT, AUTOMOD_TICKETS.EPISODE_COUNT.plus(1))
            .set(AUTOMOD_TICKETS.LAST_EPISODE_AT, at)
            .where(ColumnLookups.matches(AUTOMOD_TICKETS.TICKET_ID, ticketId))
            .and(AUTOMOD_TICKETS.EPISODE_COUNT.lt(maxEpisodes))
            .execute();
        if (admitted == 1) {
            return true;
        }
        dsl.update(AUTOMOD_TICKETS)
            .set(AUTOMOD_TICKETS.DROPPED_EPISODES, AUTOMOD_TICKETS.DROPPED_EPISODES.plus(1))
            .where(ColumnLookups.matches(AUTOMOD_TICKETS.TICKET_ID, ticketId))
            .execute();
        return false;
    }

    @Override
    public void insertEpisode(AutomodEpisodeRow episode) {
        UnitFrame.requireWrite();
        AutomodEpisodesRecord row = new AutomodEpisodesRecord();
        row.setId(TextLimits.require(AUTOMOD_EPISODES.ID, episode.id()));
        row.setTicketId(TextLimits.require(AUTOMOD_EPISODES.TICKET_ID, episode.ticketId()));
        row.setPlayerId(TextLimits.require(AUTOMOD_EPISODES.PLAYER_ID, episode.playerId()));
        row.setOutcomeTarget(TextLimits.require(AUTOMOD_EPISODES.OUTCOME_TARGET, episode.outcomeTarget()));
        row.setSource(TextLimits.require(AUTOMOD_EPISODES.SOURCE, episode.source().name()));
        row.setOpenedAt(episode.openedAt());
        row.setEvidenceJson(JSON.write(episode.evidence()));
        row.setVerdictJson(episode.verdict() == null ? null : JSON.write(StoredAnalysis.of(episode.verdict())));
        row.setDecision(TextLimits.require(AUTOMOD_EPISODES.DECISION, episode.decision().name()));
        row.setDecidedBy(TextLimits.requireIfPresent(AUTOMOD_EPISODES.DECIDED_BY, episode.decidedBy()));
        row.setDecidedAt(episode.decidedAt());
        row.setPunishmentId(TextLimits.requireIfPresent(AUTOMOD_EPISODES.PUNISHMENT_ID, episode.punishmentId()));
        row.setFingerprint(TextLimits.require(AUTOMOD_EPISODES.FINGERPRINT, episode.fingerprint()));
        row.setVersion(0);
        dsl.insertInto(AUTOMOD_EPISODES).set(row).execute();
    }

    @Override
    public List<AutomodEpisodeRow> findByTicket(String ticketId) {
        if (!TextLimits.canMatch(AUTOMOD_EPISODES.TICKET_ID, ticketId)) {
            return List.of();
        }
        return dsl.selectFrom(AUTOMOD_EPISODES)
            .where(ColumnLookups.matches(AUTOMOD_EPISODES.TICKET_ID, ticketId))
            .orderBy(AUTOMOD_EPISODES.OPENED_AT, AUTOMOD_EPISODES.ID)
            .fetch(JooqAutomodEpisodeRepository::toEpisode);
    }

    @Override
    public Optional<AutomodEpisodeRow> findEpisode(String episodeId) {
        if (!TextLimits.canMatch(AUTOMOD_EPISODES.ID, episodeId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(AUTOMOD_EPISODES)
            .where(ColumnLookups.matches(AUTOMOD_EPISODES.ID, episodeId))
            .fetchOptional(JooqAutomodEpisodeRepository::toEpisode);
    }

    @Override
    public Optional<AutomodEpisodeRow> findByPunishment(String punishmentId) {
        if (!TextLimits.canMatch(AUTOMOD_EPISODES.PUNISHMENT_ID, punishmentId)) {
            return Optional.empty();
        }
        return dsl.selectFrom(AUTOMOD_EPISODES)
            .where(ColumnLookups.matches(AUTOMOD_EPISODES.PUNISHMENT_ID, punishmentId))
            .orderBy(AUTOMOD_EPISODES.OPENED_AT.desc(), AUTOMOD_EPISODES.ID.desc())
            .limit(1)
            .fetchOptional(JooqAutomodEpisodeRepository::toEpisode);
    }

    @Override
    public boolean decide(String episodeId, EpisodeDecision decision, @Nullable String decidedBy, Instant decidedAt,
                          @Nullable String punishmentId) {
        UnitFrame.requireWrite();
        return dsl.update(AUTOMOD_EPISODES)
            .set(AUTOMOD_EPISODES.DECISION, decision.name())
            .set(AUTOMOD_EPISODES.DECIDED_BY, TextLimits.requireIfPresent(AUTOMOD_EPISODES.DECIDED_BY, decidedBy))
            .set(AUTOMOD_EPISODES.DECIDED_AT, decidedAt)
            .set(AUTOMOD_EPISODES.PUNISHMENT_ID,
                punishmentId == null ? AUTOMOD_EPISODES.PUNISHMENT_ID : DSL.val(punishmentId, AUTOMOD_EPISODES.PUNISHMENT_ID))
            .set(AUTOMOD_EPISODES.VERSION, AUTOMOD_EPISODES.VERSION.plus(1))
            .where(ColumnLookups.matches(AUTOMOD_EPISODES.ID, episodeId))
            .and(AUTOMOD_EPISODES.DECISION.eq(EpisodeDecision.PENDING.name()))
            .execute() == 1;
    }

    @Override
    public void updateVerdict(String episodeId, AIAnalysisResult verdict) {
        UnitFrame.requireWrite();
        dsl.update(AUTOMOD_EPISODES)
            .set(AUTOMOD_EPISODES.VERDICT_JSON, JSON.write(StoredAnalysis.of(verdict)))
            .set(AUTOMOD_EPISODES.VERSION, AUTOMOD_EPISODES.VERSION.plus(1))
            .where(ColumnLookups.matches(AUTOMOD_EPISODES.ID, episodeId))
            .execute();
    }

    @Override
    public int markUnreviewedWithoutAction(String ticketId, Instant at) {
        UnitFrame.requireWrite();
        return dsl.update(AUTOMOD_EPISODES)
            .set(AUTOMOD_EPISODES.DECISION, EpisodeDecision.UNREVIEWED.name())
            .set(AUTOMOD_EPISODES.DECIDED_AT, at)
            .set(AUTOMOD_EPISODES.VERSION, AUTOMOD_EPISODES.VERSION.plus(1))
            .where(ColumnLookups.matches(AUTOMOD_EPISODES.TICKET_ID, ticketId))
            .and(AUTOMOD_EPISODES.DECISION.eq(EpisodeDecision.PENDING.name()))
            .and(AUTOMOD_EPISODES.PUNISHMENT_ID.isNull())
            .execute();
    }

    @Override
    public List<String> findIdleOpenTickets(Instant lastEpisodeBefore, int limit) {
        return dsl.select(AUTOMOD_TICKETS.TICKET_ID)
            .from(AUTOMOD_TICKETS)
            .join(TICKETS).on(TICKETS.ID.eq(AUTOMOD_TICKETS.TICKET_ID))
            .where(AUTOMOD_TICKETS.LAST_EPISODE_AT.lt(lastEpisodeBefore))
            .and(TICKETS.STATUS.ne(TicketStatus.CLOSED.getId()))
            .orderBy(AUTOMOD_TICKETS.LAST_EPISODE_AT, AUTOMOD_TICKETS.TICKET_ID)
            .limit(limit)
            .fetch(AUTOMOD_TICKETS.TICKET_ID);
    }

    @Override
    public List<String> findClosedTicketsWithPendingEpisodesWithoutAction(int limit) {
        return dsl.selectDistinct(AUTOMOD_TICKETS.TICKET_ID)
            .from(AUTOMOD_TICKETS)
            .join(TICKETS).on(TICKETS.ID.eq(AUTOMOD_TICKETS.TICKET_ID))
            .join(AUTOMOD_EPISODES).on(AUTOMOD_EPISODES.TICKET_ID.eq(AUTOMOD_TICKETS.TICKET_ID))
            .where(TICKETS.STATUS.eq(TicketStatus.CLOSED.getId()))
            .and(AUTOMOD_EPISODES.DECISION.eq(EpisodeDecision.PENDING.name()))
            .and(AUTOMOD_EPISODES.PUNISHMENT_ID.isNull())
            .orderBy(AUTOMOD_TICKETS.TICKET_ID)
            .limit(limit)
            .fetch(AUTOMOD_TICKETS.TICKET_ID);
    }

    private static List<EpisodeEvidence> evidence(String json) {
        List<EpisodeEvidence> evidence = JSON.read(json, EVIDENCE);
        return evidence == null ? List.of() : evidence;
    }

    private static @Nullable AIAnalysisResult verdict(@Nullable String json) {
        StoredAnalysis stored = JSON.read(json, StoredAnalysis.class);
        return stored == null ? null : stored.toResult();
    }

    private static AutomodTicketRow toTicket(Record record) {
        AutomodTicketsRecord row = record.into(AUTOMOD_TICKETS);
        return new AutomodTicketRow(row.getTicketId(), row.getPlayerId(), row.getOutcomeTarget(), row.getOpenedAt(),
            row.getLastEpisodeAt(), row.getEpisodeCount(), row.getDroppedEpisodes());
    }

    private static AutomodEpisodeRow toEpisode(AutomodEpisodesRecord row) {
        return new AutomodEpisodeRow(row.getId(), row.getTicketId(), row.getPlayerId(), row.getOutcomeTarget(),
            EpisodeSource.valueOf(row.getSource()), row.getOpenedAt(), evidence(row.getEvidenceJson()), verdict(row.getVerdictJson()),
            EpisodeDecision.valueOf(row.getDecision()), row.getDecidedBy(), row.getDecidedAt(), row.getPunishmentId(),
            row.getFingerprint());
    }
}
