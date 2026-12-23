package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_IPS;

import gg.modl.backend.database.ConcurrentUpdateException;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.database.jooq.tables.records.PlayerIpsRecord;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.player.data.PlayerSessions;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

final class PlayerSightings {
    private final DSLContext dsl;
    private final Upserts upserts;
    private final PlayerWriter writer;

    PlayerSightings(DSLContext dsl, Upserts upserts, PlayerWriter writer) {
        this.dsl = dsl;
        this.upserts = upserts;
        this.writer = writer;
    }

    LoginRecord recordLogin(LoginUpdate update) {
        String username = PlayerColumns.storedUsername(update.username());
        Optional<PlayersRecord> existing = findHeader(update.minecraftUuid());
        if (existing.isEmpty()) {
            String id = EntityIds.next();
            if (writer.insertHeader(firstSighting(id, username, update))) {
                writer.adoptUsername(id, username, update.loggedInAt());
                return withAddress(id, true, false, update);
            }
            existing = findHeader(update.minecraftUuid());
        }
        PlayersRecord player = existing
            .orElseThrow(() -> new ConcurrentUpdateException("The player was created by a login that is not visible yet"));
        boolean renamed = !username.equals(player.getUsername());
        updateHeader(player, username, update);
        if (renamed) {
            writer.adoptUsername(player.getId(), username, update.loggedInAt());
        }
        return withAddress(player.getId(), false, player.getVoiceExemptAt() != null, update);
    }

    private static PlayersRecord firstSighting(String id, String username, LoginUpdate update) {
        PlayersRecord row = PlayerRows.minimal(id, update.minecraftUuid(), username, update.loggedInAt());
        row.setLastSkinHash(skinHash(update));
        if (update.presence() == Presence.OPEN) {
            row.setIsOnline(true);
            row.setFirstJoinAt(update.loggedInAt());
            row.setLastLoginAt(update.loggedInAt());
            row.setLastServerName(PlayerColumns.fitOrNull(PLAYERS.LAST_SERVER_NAME, update.serverName()));
            row.setSessionServerName(sessionServerName(update));
        }
        return row;
    }

    private void updateHeader(PlayersRecord player, String username, LoginUpdate update) {
        Map<Field<?>, Object> changes = new HashMap<>();
        changes.put(PLAYERS.USERNAME, username);
        changes.put(PLAYERS.USERNAME_LOWER, PlayerColumns.fit(PLAYERS.USERNAME_LOWER, PlayerColumns.usernameKey(username)));
        putIfPresent(changes, PLAYERS.LAST_SKIN_HASH, skinHash(update));
        Condition target = PLAYERS.ID.eq(player.getId());
        if (update.presence() == Presence.OPEN) {
            openSession(changes, player, update);
            target = target.and(sessionAsRead(player));
        }
        if (dsl.update(PLAYERS).set(changes).where(target).execute() == 0) {
            throw new ConcurrentUpdateException("The session of the player changed while the join was recorded");
        }
    }

    private static Condition sessionAsRead(PlayersRecord player) {
        return PLAYERS.IS_ONLINE.eq(Boolean.TRUE.equals(player.getIsOnline()))
            .and(PlayerSessionRows.unchanged(PLAYERS.LAST_LOGIN_AT, player.getLastLoginAt()))
            .and(PlayerSessionRows.unchanged(PLAYERS.LAST_LOGOUT_AT, player.getLastLogoutAt()));
    }

    private static void openSession(Map<Field<?>, Object> changes, PlayersRecord player, LoginUpdate update) {
        if (Boolean.TRUE.equals(player.getIsOnline())) {
            long played = PlayerSessions.playedSeconds(player.getLastLoginAt(), player.getLastLogoutAt(), update.loggedInAt());
            changes.put(PLAYERS.TOTAL_PLAYTIME_SECONDS, PLAYERS.TOTAL_PLAYTIME_SECONDS.plus(played));
        }
        changes.put(PLAYERS.IS_ONLINE, true);
        changes.put(PLAYERS.LAST_LOGIN_AT, update.loggedInAt());
        changes.put(PLAYERS.FIRST_JOIN_AT, DSL.when(PLAYERS.FIRST_JOIN_AT.isNull(),
            DSL.val(update.loggedInAt(), PLAYERS.FIRST_JOIN_AT)).otherwise(PLAYERS.FIRST_JOIN_AT));
        putIfPresent(changes, PLAYERS.LAST_SERVER_NAME, PlayerColumns.fitOrNull(PLAYERS.LAST_SERVER_NAME, update.serverName()));
        changes.put(PLAYERS.SESSION_SERVER_NAME, sessionServerName(update));
    }

    @Nullable
    private static String sessionServerName(LoginUpdate update) {
        return PlayerColumns.fitOrNull(PLAYERS.SESSION_SERVER_NAME, update.serverName());
    }

    @Nullable
    private static String skinHash(LoginUpdate update) {
        return PlayerColumns.storedSkinHash(update.skinHash());
    }

    private LoginRecord withAddress(String id, boolean created, boolean voiceExempt, LoginUpdate update) {
        String address = PlayerColumns.storableAddress(update.ip());
        if (address != null) {
            recordAddress(id, address, update.geo(), update.loggedInAt());
        }
        return new LoginRecord(id, created, voiceExempt);
    }

    void recordAddress(String playerId, String address, @Nullable IpGeo geo, Instant seenAt) {
        PlayerIpsRecord row = PlayerRows.address(playerId, address, geo, seenAt, seenAt, 1L);
        Map<Field<?>, Object> seenAgain = new HashMap<>();
        seenAgain.put(PLAYER_IPS.LAST_SEEN_AT, seenAt);
        seenAgain.put(PLAYER_IPS.RETAINED_UNTIL_AT, null);
        seenAgain.put(PLAYER_IPS.LOGIN_COUNT, PLAYER_IPS.LOGIN_COUNT.plus(1L));
        if (geo != null) {
            seenAgain.put(PLAYER_IPS.IS_PROXY, geo.proxy());
            seenAgain.put(PLAYER_IPS.IS_HOSTING, geo.hosting());
            putIfPresent(seenAgain, PLAYER_IPS.COUNTRY, row.getCountry());
            putIfPresent(seenAgain, PLAYER_IPS.REGION, row.getRegion());
            putIfPresent(seenAgain, PLAYER_IPS.ASN, row.getAsn());
        }
        upserts.onPrimaryKey(PLAYER_IPS, row, seenAgain);
    }

    private static void putIfPresent(Map<Field<?>, Object> changes, Field<String> field, @Nullable String value) {
        if (value != null) {
            changes.put(field, value);
        }
    }

    private Optional<PlayersRecord> findHeader(String uuid) {
        return dsl.selectFrom(PLAYERS).where(PLAYERS.MINECRAFT_UUID.eq(PlayerColumns.uuid(uuid))).fetchOptional();
    }
}
