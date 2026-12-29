package gg.modl.backend.punishment.data;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeIndex;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class IdentityRestrictionCategoryTest {
    private static final Map<Integer, PunishmentType> DEFAULTS = PunishmentTypeIndex.byOrdinal(DefaultPunishmentTypes.getAll());
    private static final int CHEATING_ORDINAL = 14;

    @ParameterizedTest
    @CsvSource({
        "10, blockedName, BadName, BAN",
        "11, blockedSkin, 0a1b2c, BAN",
        "11, blockedSkin, default, BAN",
        "10, blockedName, Unknown, NONE",
        "10, blockedName, '', NONE",
        "10, blockedSkin, 0a1b2c, NONE",
        "11, blockedName, BadName, NONE"
    })
    void aRestrictionBansOnlyWhenSomethingKnownCanLiftIt(int ordinal, String key, String value, ResolvedCategory expected) {
        PunishmentDataView data = PunishmentDataView.ofMap(new HashMap<>(Map.of(key, value)));

        assertThat(EnforcementCategoryResolver.resolve(DEFAULTS.get(ordinal), data)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"10", "11"})
    void anOlderRecordWithoutALiftValueNeverBecomesABan(int ordinal) {
        PunishmentDataView data = PunishmentDataView.ofMap(new HashMap<>(Map.of("severity", "regular")));

        assertThat(EnforcementCategoryResolver.resolve(DEFAULTS.get(ordinal), data)).isEqualTo(ResolvedCategory.NONE);
    }

    @ParameterizedTest
    @CsvSource({
        "10, true, false",
        "11, false, true",
        "14, false, false",
        "2, false, false"
    })
    void onlyTheIdentityTheTypeRestrictsIsKept(int ordinal, boolean keepsName, boolean keepsSkin) {
        PunishmentDataView data = blockedIdentities();

        IdentityRestriction.retainRestricted(DEFAULTS.get(ordinal), data);

        assertThat(data.blockedName()).isEqualTo(keepsName ? "BadName" : null);
        assertThat(data.blockedSkin()).isEqualTo(keepsSkin ? "0a1b2c" : null);
    }

    @Test
    void aCustomTypeThatRestrictsNothingIsNotLiftedByAnImportedIdentity() {
        Punishment punishment = PunishmentStore.draft("P1", CHEATING_ORDINAL, null, Instant.EPOCH, null);
        punishment.data().setBlockedName("BadName");
        punishment.data().setBlockedSkin("0a1b2c");

        IdentityRestriction.retainRestricted(DEFAULTS.get(CHEATING_ORDINAL), punishment.data());

        assertThat(IdentityRestriction.liftReason(punishment, "OtherName", "ffffff")).isEmpty();
    }

    @Test
    void anUnknownTypeKeepsTheStoredIdentities() {
        PunishmentDataView data = blockedIdentities();

        IdentityRestriction.retainRestricted(null, data);

        assertThat(data.blockedName()).isEqualTo("BadName");
        assertThat(data.blockedSkin()).isEqualTo("0a1b2c");
    }

    private static PunishmentDataView blockedIdentities() {
        return PunishmentDataView.ofMap(new HashMap<>(Map.of(
            PunishmentData.BLOCKED_NAME, "BadName",
            PunishmentData.BLOCKED_SKIN, "0a1b2c")));
    }
}
