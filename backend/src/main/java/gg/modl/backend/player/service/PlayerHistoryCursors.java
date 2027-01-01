package gg.modl.backend.player.service;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.repository.PlayerNoteCursor;
import gg.modl.backend.punishment.repository.PunishmentListCursor;
import java.time.DateTimeException;
import java.time.Instant;

final class PlayerHistoryCursors {
    static final PunishmentListCursor NEWEST_PUNISHMENT = new PunishmentListCursor(Long.MAX_VALUE, "");
    private static final String SEPARATOR = "_";
    private static final String INVALID = "Invalid cursor";

    private PlayerHistoryCursors() {
    }

    static String encode(PlayerNoteCursor cursor) {
        return cursor.date().toEpochMilli() + SEPARATOR + cursor.sequence();
    }

    static String encode(PunishmentListCursor cursor) {
        return cursor.key() + SEPARATOR + cursor.id();
    }

    static PlayerNoteCursor note(String encoded) {
        try {
            return new PlayerNoteCursor(Instant.ofEpochMilli(keyOf(encoded)), Integer.parseInt(tieOf(encoded)));
        } catch (NumberFormatException | DateTimeException malformed) {
            throw new ValidationException(INVALID, malformed);
        }
    }

    static PunishmentListCursor punishment(String encoded) {
        try {
            PunishmentListCursor cursor = new PunishmentListCursor(keyOf(encoded), tieOf(encoded));
            if (!cursor.equals(NEWEST_PUNISHMENT) && !TextLimits.canMatch(PUNISHMENTS.ID, cursor.id())) {
                throw new ValidationException(INVALID);
            }
            return cursor;
        } catch (NumberFormatException malformed) {
            throw new ValidationException(INVALID, malformed);
        }
    }

    private static long keyOf(String encoded) {
        return Long.parseLong(encoded.substring(0, separatorIn(encoded)));
    }

    private static String tieOf(String encoded) {
        return encoded.substring(separatorIn(encoded) + SEPARATOR.length());
    }

    private static int separatorIn(String encoded) {
        int separator = encoded.indexOf(SEPARATOR);
        if (separator < 0) {
            throw new ValidationException(INVALID);
        }
        return separator;
    }
}
