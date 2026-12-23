package gg.modl.minecraft.api;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentClassificationTest {
    private static final int CUSTOM_ORDINAL = 10;

    private final PunishmentTypeClassifier classifier = new UnpopulatedClassifier();

    @BeforeEach
    void installUnpopulatedClassifier() {
        PunishmentTypeClassifiers.install(classifier);
    }

    @AfterEach
    void uninstallClassifier() {
        PunishmentTypeClassifiers.uninstall(classifier);
    }

    @Test
    void aTypeNamedLikeABanIsNotABanBeforeTheTypesAreKnown() {
        Punishment punishment = named("Banner griefing", CUSTOM_ORDINAL);

        assertFalse(punishment.isBanType());
        assertFalse(punishment.isMuteType());
    }

    @Test
    void aTypeNamedLikeAMuteIsNotAMuteBeforeTheTypesAreKnown() {
        assertFalse(named("Unmuted spam", CUSTOM_ORDINAL).isMuteType());
    }

    @Test
    void administrativeOrdinalsAreClassifiedBeforeTheTypesAreKnown() {
        assertTrue(named("Griefing", PunishmentTypeClassifier.ORDINAL_BAN).isBanType());
        assertTrue(named("Griefing", PunishmentTypeClassifier.ORDINAL_MUTE).isMuteType());
        assertTrue(named("Griefing", PunishmentTypeClassifier.ORDINAL_KICK).isKickType());
    }

    @Test
    void aSimplePunishmentWithoutACategoryIsNeitherABanNorAMute() {
        for (int ordinal : new int[] {PunishmentTypeClassifier.ORDINAL_BAN, PunishmentTypeClassifier.ORDINAL_MUTE, CUSTOM_ORDINAL}) {
            SimplePunishment uncategorized = simple("Griefing", null, ordinal);
            assertFalse(uncategorized.isBan(), String.valueOf(ordinal));
            assertFalse(uncategorized.isMute(), String.valueOf(ordinal));
        }
    }

    @Test
    void aSimplePunishmentIsAKickByItsOrdinal() {
        for (String typeName : new String[] {"BAN", "MUTE", "KICK"}) {
            assertFalse(simple(typeName, null, CUSTOM_ORDINAL).isKick(), typeName);
        }
        assertTrue(simple("Griefing", "OTHER", PunishmentTypeClassifier.ORDINAL_KICK).isKick());
    }

    @Test
    void theBackendCategoryDecidesWhenItIsSent() {
        assertTrue(simple("Griefing", "BAN", CUSTOM_ORDINAL).isBan());
        assertTrue(simple("Griefing", "MUTE", CUSTOM_ORDINAL).isMute());
        assertFalse(simple("Griefing", "OTHER", PunishmentTypeClassifier.ORDINAL_BAN).isBan());
    }

    private static SimplePunishment simple(String type, @Nullable String category, int ordinal) {
        return new SimplePunishment(type, category, null, "", "P", null, null, null, true, ordinal, false, true, false);
    }

    private static Punishment named(String typeName, int ordinal) {
        return Punishment.builder().id("P").typeOrdinal(ordinal)
                .dataMap(Collections.singletonMap("typeName", (Object) typeName)).build();
    }

    private static final class UnpopulatedClassifier implements PunishmentTypeClassifier {
        @Override
        public boolean isPopulated() {
            return false;
        }

        @Override
        public boolean isBan(int ordinal) {
            return ordinal >= ORDINAL_BAN && ordinal <= ORDINAL_BLACKLIST;
        }

        @Override
        public boolean isMute(int ordinal) {
            return ordinal == ORDINAL_MUTE;
        }

        @Override
        public boolean isKick(int ordinal) {
            return ordinal == ORDINAL_KICK;
        }
    }
}
