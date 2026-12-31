package gg.modl.backend.database.expiry;

import static gg.modl.backend.database.jooq.Tables.APPEAL_CODES;
import static gg.modl.backend.database.jooq.Tables.AUTH_CODES;
import static gg.modl.backend.database.jooq.Tables.EVIDENCE_UPLOAD_TOKENS;
import static gg.modl.backend.database.jooq.Tables.INVITATIONS;
import static gg.modl.backend.database.jooq.Tables.MINECRAFT_LINK_CODES;
import static gg.modl.backend.database.jooq.Tables.PANEL_LOGIN_TOKENS;
import static gg.modl.backend.database.jooq.Tables.PANEL_SESSIONS;
import static gg.modl.backend.database.jooq.Tables.PASSWORD_RESET_TOKENS;
import static gg.modl.backend.database.jooq.Tables.TICKET_VERIFICATIONS;
import static gg.modl.backend.database.jooq.Tables.WEBAUTHN_CHALLENGES;

import java.util.List;

public final class ShortLivedCredentials {
    public static final List<ExpiringRows> ROWS = List.of(
        new ExpiringRows(INVITATIONS, INVITATIONS.EXPIRES_AT),
        new ExpiringRows(TICKET_VERIFICATIONS, TICKET_VERIFICATIONS.EXPIRES_AT),
        new ExpiringRows(WEBAUTHN_CHALLENGES, WEBAUTHN_CHALLENGES.EXPIRES_AT),
        new ExpiringRows(PANEL_SESSIONS, PANEL_SESSIONS.EXPIRES_AT),
        new ExpiringRows(PASSWORD_RESET_TOKENS, PASSWORD_RESET_TOKENS.EXPIRES_AT),
        new ExpiringRows(AUTH_CODES, AUTH_CODES.EXPIRES_AT),
        new ExpiringRows(PANEL_LOGIN_TOKENS, PANEL_LOGIN_TOKENS.EXPIRES_AT),
        new ExpiringRows(MINECRAFT_LINK_CODES, MINECRAFT_LINK_CODES.EXPIRES_AT),
        new ExpiringRows(EVIDENCE_UPLOAD_TOKENS, EVIDENCE_UPLOAD_TOKENS.EXPIRES_AT),
        new ExpiringRows(APPEAL_CODES, APPEAL_CODES.EXPIRES_AT));

    private ShortLivedCredentials() {
    }
}
