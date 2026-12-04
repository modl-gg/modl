package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.player.data.PlayerSessions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record4;
import org.jooq.SelectJoinStep;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

final class PlayerSessionRows {
    private final DSLContext dsl;

    PlayerSessionRows(DSLContext dsl) {
        this.dsl = dsl;
    }

    int endAll(Condition players, Instant at) {
        return apply(selectSessions()
            .where(players)
            .and(PLAYERS.IS_ONLINE.eq(true))
            .fetch(row -> SessionChange.of(Kind.END, row)), null, at).size();
    }

    boolean hasChanges(SessionReport report) {
        return !changes(report).isEmpty();
    }

    Set<String> reconcile(SessionReport report) {
        return apply(changes(report), report.serverName(), report.at());
    }

    private List<SessionChange> changes(SessionReport report) {
        Set<String> present = new LinkedHashSet<>();
        report.presentUuids().forEach(uuid -> present.add(PlayerColumns.uuid(uuid)));
        List<SessionChange> changes = new ArrayList<>();
        selectSessions()
            .where(PLAYERS.IS_ONLINE.eq(true))
            .and(ownedBy(report.serverName()))
            .and(settled(PLAYERS.LAST_LOGIN_AT, report.settledBefore()))
            .fetch()
            .forEach(online -> {
                if (!present.contains(online.value2())) {
                    changes.add(SessionChange.of(Kind.END, online));
                }
            });
        changes.addAll(InClauseChunks.collect(present, chunk -> selectSessions()
            .where(PLAYERS.MINECRAFT_UUID.in(chunk))
            .and(PLAYERS.IS_ONLINE.eq(false))
            .and(settled(PLAYERS.LAST_LOGOUT_AT, report.settledBefore()))
            .fetch(row -> SessionChange.of(Kind.RESUME, row))));
        return changes;
    }

    private SelectJoinStep<Record4<String, String, Instant, Instant>> selectSessions() {
        return dsl.select(PLAYERS.ID, PLAYERS.MINECRAFT_UUID, PLAYERS.LAST_LOGIN_AT, PLAYERS.LAST_LOGOUT_AT).from(PLAYERS);
    }

    private Set<String> apply(List<SessionChange> changes, @Nullable String serverName, Instant at) {
        Set<String> changed = new LinkedHashSet<>();
        for (SessionChange change : changes.stream().sorted(Comparator.comparing(SessionChange::playerId)).toList()) {
            int updated = switch (change.kind()) {
                case END -> end(change, at);
                case RESUME -> resume(change, serverName);
            };
            if (updated > 0) {
                changed.add(change.minecraftUuid());
            }
        }
        return changed;
    }

    private int end(SessionChange session, Instant at) {
        Instant countedFrom = PlayerSessions.countedFrom(session.loggedInAt(), session.loggedOutAt());
        long played = countedFrom == null ? 0L : PlayerSessions.countedSeconds(Duration.between(countedFrom, at));
        return dsl.update(PLAYERS)
            .set(PLAYERS.IS_ONLINE, false)
            .set(PLAYERS.LAST_LOGOUT_AT, at)
            .set(PLAYERS.TOTAL_PLAYTIME_SECONDS, PLAYERS.TOTAL_PLAYTIME_SECONDS.plus(played))
            .where(PLAYERS.ID.eq(session.playerId()))
            .and(PLAYERS.IS_ONLINE.eq(true))
            .and(unchanged(PLAYERS.LAST_LOGIN_AT, session.loggedInAt()))
            .and(unchanged(PLAYERS.LAST_LOGOUT_AT, session.loggedOutAt()))
            .execute();
    }

    private int resume(SessionChange session, @Nullable String serverName) {
        return dsl.update(PLAYERS)
            .set(PLAYERS.IS_ONLINE, true)
            .set(PLAYERS.SESSION_SERVER_NAME, PlayerColumns.fitOrNull(PLAYERS.SESSION_SERVER_NAME, serverName))
            .where(PLAYERS.ID.eq(session.playerId()))
            .and(PLAYERS.IS_ONLINE.eq(false))
            .and(unchanged(PLAYERS.LAST_LOGOUT_AT, session.loggedOutAt()))
            .execute();
    }

    static Condition ownedBy(@Nullable String serverNameOrNull) {
        String serverName = PlayerColumns.fitOrNull(PLAYERS.SESSION_SERVER_NAME, serverNameOrNull);
        return serverName == null ? DSL.noCondition() : PLAYERS.SESSION_SERVER_NAME.eq(serverName);
    }

    private static Condition settled(Field<Instant> moment, Instant settledBefore) {
        return moment.isNull().or(moment.lt(settledBefore));
    }

    private static Condition unchanged(Field<Instant> moment, @Nullable Instant read) {
        return read == null ? moment.isNull() : moment.eq(read);
    }

    private enum Kind {
        END,
        RESUME
    }

    private record SessionChange(Kind kind, String playerId, String minecraftUuid,
                                 @Nullable Instant loggedInAt, @Nullable Instant loggedOutAt) {
        static SessionChange of(Kind kind, Record4<String, String, Instant, Instant> row) {
            return new SessionChange(kind, row.value1(), row.value2(), row.value3(), row.value4());
        }
    }
}
