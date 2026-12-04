package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;

import gg.modl.backend.database.ColumnLookups;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.jooq.Condition;
import org.jspecify.annotations.Nullable;

public final class IssuerConditions {
    private IssuerConditions() {
    }

    public static Condition issuedByStaff(Collection<String> names, @Nullable String staffId) {
        List<String> lowered = names.stream().map(name -> name.toLowerCase(Locale.ROOT)).toList();
        Condition byName = ColumnLookups.matchesAny(PUNISHMENTS.ISSUER_NAME_LOWER, lowered);
        Condition byId = ColumnLookups.matches(PUNISHMENTS.ISSUER_ID, staffId);
        return PUNISHMENTS.ISSUER_KIND.eq(PunishmentIssuerKind.STAFF.name()).and(byName.or(byId));
    }

    static Condition issuedByStaff(IssuerMatch issuer) {
        return issuedByStaff(issuer.issuerName() == null ? List.of() : List.of(issuer.issuerName()), issuer.issuerId());
    }
}
