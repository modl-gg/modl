package gg.modl.minecraft.api;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void theStoredCategoryDecidesOverTheSettingsOfTheType() {
        Punishment storedBan = stored(EnforcementCategory.BAN, PunishmentTypeClassifier.ORDINAL_MUTE);
        Punishment storedMute = stored(EnforcementCategory.MUTE, PunishmentTypeClassifier.ORDINAL_BAN);

        assertTrue(storedBan.isBanType());
        assertFalse(storedBan.isMuteType());
        assertTrue(storedMute.isMuteType());
        assertFalse(storedMute.isBanType());
        assertTrue(stored(null, PunishmentTypeClassifier.ORDINAL_BAN).isBanType());
    }

    @Test
    void onlyTheTwoEnforcingCategoriesAreReadFromTheWire() {
        assertEquals(EnforcementCategory.BAN, EnforcementCategory.fromWire("BAN"));
        assertEquals(EnforcementCategory.MUTE, EnforcementCategory.fromWire("MUTE"));
        for (String other : new String[] {null, "", " ", "KICK", "ban"}) assertNull(EnforcementCategory.fromWire(other), other);
    }

    @Test
    void aPunishmentHasEndedOnceItsTimeIsOverOrItWasLifted() {
        long started = 1_000L;
        Punishment timed = started(started, 500L).build();
        Punishment pardoned = started(started, null)
                .modifications(Collections.singletonList(pardonAt(started + 100L))).build();

        assertFalse(timed.hasEnded(started + 500L));
        assertTrue(timed.hasEnded(started + 501L));
        assertFalse(started(started, null).build().hasEnded(Long.MAX_VALUE));
        assertTrue(pardoned.hasEnded(started + 101L));
        assertTrue(named("Kick", PunishmentTypeClassifier.ORDINAL_KICK).hasEnded(started));
    }

    @Test
    void aPunishmentThatNeverStartedHasNotEnded() {
        Punishment waiting = Punishment.builder().id("P").typeOrdinal(PunishmentTypeClassifier.ORDINAL_BAN)
                .dataMap(Collections.singletonMap("duration", (Object) 500L)).build();

        assertFalse(waiting.hasEnded(Long.MAX_VALUE));
    }

    private static Punishment.PunishmentBuilder started(long startedAt, @Nullable Long duration) {
        return Punishment.builder().id("P").typeOrdinal(PunishmentTypeClassifier.ORDINAL_BAN)
                .started(Instant.ofEpochMilli(startedAt))
                .dataMap(Collections.singletonMap("duration", (Object) duration));
    }

    private static Modification pardonAt(long issuedAt) {
        return new Modification(Modification.Type.MANUAL_PARDON, "Mod", Instant.ofEpochMilli(issuedAt), null, null, null, null);
    }

    private static Punishment stored(@Nullable EnforcementCategory category, int ordinal) {
        return Punishment.builder().id("P").typeOrdinal(ordinal).category(category).build();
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
