package gg.modl.backend.punishment.repository;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;

import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.staff.data.StaffNameKey;
import java.util.Collection;
import java.util.List;
import org.jooq.Condition;
import org.jspecify.annotations.Nullable;

public final class IssuerConditions {
    private IssuerConditions() {
    }

    public static Condition issuedByStaff(Collection<String> names, @Nullable String staffId) {
        if (staffId == null) {
            return issuedByStaffKind(byName(names));
        }
        Condition unattributed = PUNISHMENTS.ISSUER_ID.isNull().and(byName(names));
        return issuedByStaffKind(ColumnLookups.matches(PUNISHMENTS.ISSUER_ID, staffId).or(unattributed));
    }

    static Condition issuedByStaff(IssuerMatch issuer) {
        return issuedByStaff(names(issuer), issuer.issuerId());
    }

    private static Condition issuedByStaffKind(Condition issuer) {
        return PUNISHMENTS.ISSUER_KIND.eq(PunishmentIssuerKind.STAFF.name()).and(issuer);
    }

    private static Condition byName(Collection<String> names) {
        List<String> lowered = names.stream().map(StaffNameKey::of).toList();
        return ColumnLookups.matchesAny(PUNISHMENTS.ISSUER_NAME_LOWER, lowered);
    }

    private static List<String> names(IssuerMatch issuer) {
        String name = issuer.issuerName();
        return name == null ? List.of() : List.of(name);
    }
}
