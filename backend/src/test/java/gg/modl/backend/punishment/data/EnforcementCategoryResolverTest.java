package gg.modl.backend.punishment.data;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.type.DurationDetail;
import gg.modl.backend.punishment.type.OffenseLevelDurations;
import gg.modl.backend.punishment.type.PunishmentDurations;
import gg.modl.backend.punishment.type.PunishmentType;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EnforcementCategoryResolverTest {
    private static final int CUSTOM_ORDINAL = 30;

    @ParameterizedTest
    @CsvSource({
        "Urban conduct, mute, MUTE",
        "Kickback, ban, BAN",
        "Muted words, ban, BAN",
        "Banter, mute, MUTE"
    })
    void aCustomTypeIsEnforcedFromItsDurationsWhateverItsCategorySays(String category, String durationType,
                                                                      ResolvedCategory expected) {
        PunishmentType type = custom(category).durations(durations(durationType)).build();

        assertThat(EnforcementCategoryResolver.resolve(type, regular())).isEqualTo(expected);
    }

    @Test
    void aCustomTypeWithoutDurationsIsNotEnforcedEvenWhenItsCategoryNamesABan() {
        assertThat(EnforcementCategoryResolver.resolve(custom("Ban").build(), regular())).isEqualTo(ResolvedCategory.NONE);
        assertThat(custom("Kick").build().isKick()).isFalse();
        assertThat(custom("Mute").build().isMute()).isFalse();
    }

    @Test
    void coreTypesKeepTheirFixedCategory() {
        assertThat(core(0).isKick()).isTrue();
        assertThat(core(1).isMute()).isTrue();
        assertThat(core(2).isBan()).isTrue();
        assertThat(EnforcementCategoryResolver.resolve(core(1), regular())).isEqualTo(ResolvedCategory.MUTE);
    }

    private static PunishmentType.PunishmentTypeBuilder custom(String category) {
        return PunishmentType.builder().ordinal(CUSTOM_ORDINAL).name("Custom").category(category).customizable(true);
    }

    private static PunishmentType core(int ordinal) {
        return PunishmentType.builder().ordinal(ordinal).name("Core").category("Administrative").build();
    }

    private static PunishmentDurations durations(String type) {
        OffenseLevelDurations levels = new OffenseLevelDurations(
            new DurationDetail(1, "days", type),
            new DurationDetail(3, "days", type),
            new DurationDetail(7, "days", type));
        return new PunishmentDurations(levels, levels, levels);
    }

    private static PunishmentDataView regular() {
        return PunishmentDataView.ofMap(new HashMap<>(Map.of("severity", "regular")));
    }
}
