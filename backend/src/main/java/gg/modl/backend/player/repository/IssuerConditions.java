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
        Condition byId = ColumnLookups.matches(PUNISHMENTS.ISSUER_ID, staffId);
        return issuedByStaffKind(byName(names).or(byId));
    }

    static Condition issuedByStaff(IssuerMatch issuer) {
        return issuedByStaff(names(issuer), issuer.issuerId());
    }

    static Condition issuedByStaffMember(IssuerMatch issuer) {
        String staffId = issuer.issuerId();
        if (staffId == null) {
            return issuedByStaff(issuer);
        }
        Condition unattributed = PUNISHMENTS.ISSUER_ID.isNull().and(byName(names(issuer)));
        return issuedByStaffKind(ColumnLookups.matches(PUNISHMENTS.ISSUER_ID, staffId).or(unattributed));
    }

    private static Condition issuedByStaffKind(Condition issuer) {
        return PUNISHMENTS.ISSUER_KIND.eq(PunishmentIssuerKind.STAFF.name()).and(issuer);
    }

    private static Condition byName(Collection<String> names) {
        List<String> lowered = names.stream().map(name -> name.toLowerCase(Locale.ROOT)).toList();
        return ColumnLookups.matchesAny(PUNISHMENTS.ISSUER_NAME_LOWER, lowered);
    }

    private static List<String> names(IssuerMatch issuer) {
        String name = issuer.issuerName();
        return name == null ? List.of() : List.of(name);
    }
}
