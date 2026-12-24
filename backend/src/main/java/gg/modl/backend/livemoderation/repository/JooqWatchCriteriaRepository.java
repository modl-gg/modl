package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;

import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.ticket.data.TicketCategory;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqWatchCriteriaRepository implements WatchCriteriaRepository {
    private static final List<String> REPORT_TYPES = Arrays.stream(TicketCategory.values())
        .filter(TicketCategory::isReport)
        .map(TicketCategory::getId)
        .toList();

    private final DSLContext dsl;

    @Override
    public List<String> findRepeatedlyReported(Instant since, int minimumReporters, int limit) {
        return dsl.select(TICKETS.REPORTED_PLAYER_UUID)
            .from(TICKETS)
            .where(TICKETS.TYPE.in(REPORT_TYPES))
            .and(TICKETS.CREATED_AT.ge(since))
            .and(TICKETS.REPORTED_PLAYER_UUID.isNotNull())
            .and(TICKETS.CREATOR_UUID.isNotNull())
            .groupBy(TICKETS.REPORTED_PLAYER_UUID)
            .having(DSL.countDistinct(TICKETS.CREATOR_UUID).ge(minimumReporters))
            .orderBy(DSL.max(TICKETS.CREATED_AT).desc(), TICKETS.REPORTED_PLAYER_UUID)
            .limit(limit)
            .fetch(TICKETS.REPORTED_PLAYER_UUID);
    }

    @Override
    public List<String> findRecentlyMuted(Instant endedSince, Instant now, int limit) {
        return dsl.select(PLAYERS.MINECRAFT_UUID)
            .from(PUNISHMENTS)
            .join(PLAYERS).on(PLAYERS.ID.eq(PUNISHMENTS.PLAYER_ID))
            .where(PUNISHMENTS.ENFORCEMENT_CATEGORY.eq(ResolvedCategory.MUTE.name()))
            .and(PUNISHMENTS.STARTED_AT.isNotNull())
            .and(PUNISHMENTS.ACTIVE_UNTIL_AT.ge(endedSince))
            .and(PUNISHMENTS.ACTIVE_UNTIL_AT.le(now))
            .groupBy(PLAYERS.MINECRAFT_UUID)
            .orderBy(DSL.max(PUNISHMENTS.ACTIVE_UNTIL_AT).desc(), PLAYERS.MINECRAFT_UUID)
            .limit(limit)
            .fetch(PLAYERS.MINECRAFT_UUID);
    }

    @Override
    public List<String> findNewPlayers(Instant firstJoinedSince, int limit) {
        return dsl.select(PLAYERS.MINECRAFT_UUID)
            .from(PLAYERS)
            .where(PLAYERS.FIRST_JOIN_AT.ge(firstJoinedSince))
            .orderBy(PLAYERS.FIRST_JOIN_AT.desc(), PLAYERS.MINECRAFT_UUID)
            .limit(limit)
            .fetch(PLAYERS.MINECRAFT_UUID);
    }
}
