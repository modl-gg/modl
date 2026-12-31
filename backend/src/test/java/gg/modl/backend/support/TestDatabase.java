package gg.modl.backend.support;

import static gg.modl.backend.database.jooq.Tables.APPEAL_CODES;
import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_USERNAMES;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.SETTINGS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_TAGS;

import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.database.jooq.tables.records.PunishmentsRecord;
import gg.modl.backend.database.jooq.tables.records.TicketsRecord;
import java.util.List;
import java.util.Optional;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;

public final class TestDatabase {
    private static volatile TestDatabase instance;

    private final DSLContext dsl;

    private TestDatabase(DSLContext dsl) {
        this.dsl = dsl;
    }

    public static TestDatabase getInstance() {
        if (instance == null) {
            synchronized (TestDatabase.class) {
                if (instance == null) {
                    instance = new TestDatabase(InProcessServer.get().dsl());
                }
            }
        }
        return instance;
    }

    public List<PlayersRecord> players(int limit) {
        return dsl.selectFrom(PLAYERS).orderBy(PLAYERS.CREATED_AT, PLAYERS.ID).limit(limit).fetch();
    }

    public Optional<PlayersRecord> anyPunishedPlayer() {
        return dsl.selectFrom(PLAYERS)
            .whereExists(DSL.selectOne().from(PUNISHMENTS).where(PUNISHMENTS.PLAYER_ID.eq(PLAYERS.ID)))
            .orderBy(PLAYERS.ID)
            .limit(1)
            .fetchOptional();
    }

    public Optional<String> settingsJson(String type) {
        return dsl.select(SETTINGS.DATA_JSON).from(SETTINGS).where(SETTINGS.TYPE.eq(type)).fetchOptional(SETTINGS.DATA_JSON);
    }

    public PlayersRecord findPlayerByUuid(String uuid) {
        return dsl.selectFrom(PLAYERS).where(PLAYERS.MINECRAFT_UUID.eq(uuid)).fetchOne();
    }

    public List<String> usernamesOf(PlayersRecord player) {
        return dsl.select(PLAYER_USERNAMES.USERNAME)
            .from(PLAYER_USERNAMES)
            .where(PLAYER_USERNAMES.PLAYER_ID.eq(player.getId()))
            .fetch(PLAYER_USERNAMES.USERNAME);
    }

    public List<String> notesOf(PlayersRecord player) {
        return dsl.select(PLAYER_NOTES.BODY)
            .from(PLAYER_NOTES)
            .where(PLAYER_NOTES.PLAYER_ID.eq(player.getId()))
            .fetch(PLAYER_NOTES.BODY);
    }

    public PunishmentsRecord findPunishmentInPlayer(String playerUuid, String punishmentId) {
        return dsl.selectFrom(PUNISHMENTS)
            .where(PUNISHMENTS.ID.eq(punishmentId))
            .and(PUNISHMENTS.PLAYER_ID.in(DSL.select(PLAYERS.ID).from(PLAYERS).where(PLAYERS.MINECRAFT_UUID.eq(playerUuid))))
            .fetchOne();
    }

    public TicketsRecord findTicketById(String ticketId) {
        return dsl.selectFrom(TICKETS).where(TICKETS.ID.eq(ticketId)).fetchOne();
    }

    public String findAppealCode(String punishmentId) {
        return dsl.select(APPEAL_CODES.CODE).from(APPEAL_CODES).where(APPEAL_CODES.PUNISHMENT_ID.eq(punishmentId))
            .fetchSingle(APPEAL_CODES.CODE);
    }

    public List<String> tagsOf(TicketsRecord ticket) {
        return dsl.select(TICKET_TAGS.TAG)
            .from(TICKET_TAGS)
            .where(TICKET_TAGS.TICKET_ID.eq(ticket.getId()))
            .fetch(TICKET_TAGS.TAG);
    }
}
