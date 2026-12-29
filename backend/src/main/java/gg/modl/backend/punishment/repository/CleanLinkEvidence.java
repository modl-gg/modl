package gg.modl.backend.punishment.repository;

import static gg.modl.backend.database.jooq.Tables.IP_LOOKUPS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_IPS;

import gg.modl.backend.database.jooq.tables.PlayerIps;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.iplookup.model.VpnStatus;
import gg.modl.backend.player.repository.PlayerLinkRows;
import org.jooq.Condition;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

final class CleanLinkEvidence {
    private CleanLinkEvidence() {
    }

    static Condition currentlyShared(String playerId, Field<String> otherPlayerId, int sharedAccountLimit) {
        PlayerIps mine = PLAYER_IPS.as("evidence_mine");
        PlayerIps theirs = PLAYER_IPS.as("evidence_theirs");
        return DSL.exists(DSL.selectOne()
            .from(mine)
            .join(theirs).on(theirs.IP.eq(mine.IP))
            .join(IP_LOOKUPS).on(IP_LOOKUPS.IP.eq(mine.IP))
            .where(ColumnLookups.matches(mine.PLAYER_ID, playerId))
            .and(theirs.PLAYER_ID.eq(otherPlayerId))
            .and(mine.IS_PROXY.isFalse())
            .and(theirs.IS_PROXY.isFalse())
            .and(IP_LOOKUPS.VPN.eq(VpnStatus.NO.name()))
            .and(PlayerLinkRows.accountBeyond(mine.IP, null, sharedAccountLimit).isNull()));
    }

    static Condition cleanSharerAt(PlayerIps theirs, String address, @Nullable String excludedPlayerId,
                                   int sharedAccountLimit) {
        int otherAccountsAllowed = sharedAccountLimit - 1;
        return theirs.IP.eq(address)
            .and(theirs.IS_PROXY.isFalse())
            .and(DSL.exists(DSL.selectOne().from(IP_LOOKUPS)
                .where(IP_LOOKUPS.IP.eq(address))
                .and(IP_LOOKUPS.VPN.eq(VpnStatus.NO.name()))))
            .and(PlayerLinkRows.accountBeyond(DSL.val(address, PLAYER_IPS.IP), excludedPlayerId, otherAccountsAllowed).isNull());
    }
}
