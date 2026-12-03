package gg.modl.minecraft.api;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistryPunishmentTypeClassifierTest {
    private static final int CUSTOM_BAN = 12, CUSTOM_MUTE = 13;

    private final RegistryPunishmentTypeClassifier classifier = new RegistryPunishmentTypeClassifier();

    @Test
    void isNotPopulatedBeforeTheFirstReplace() {
        assertFalse(classifier.isPopulated());
    }

    @Test
    void anUnpopulatedRegistryFallsBackToTheAdministrativeOrdinals() {
        for (int ordinal = PunishmentTypeClassifier.ORDINAL_BAN; ordinal <= PunishmentTypeClassifier.ORDINAL_BLACKLIST; ordinal++) {
            assertTrue(classifier.isBan(ordinal));
            assertFalse(classifier.isMute(ordinal));
            assertFalse(classifier.isKick(ordinal));
        }
        assertTrue(classifier.isMute(PunishmentTypeClassifier.ORDINAL_MUTE));
        assertFalse(classifier.isBan(PunishmentTypeClassifier.ORDINAL_MUTE));
        assertTrue(classifier.isKick(PunishmentTypeClassifier.ORDINAL_KICK));
        assertFalse(classifier.isBan(PunishmentTypeClassifier.ORDINAL_KICK));
        assertFalse(classifier.isMute(PunishmentTypeClassifier.ORDINAL_KICK));
        assertFalse(classifier.isBan(CUSTOM_BAN));
        assertFalse(classifier.isMute(CUSTOM_MUTE));
    }

    @Test
    void aReplacedClassificationOverridesTheOrdinalFallback() {
        classifier.replace(Collections.singletonMap(PunishmentTypeClassifier.ORDINAL_BLACKLIST, new PunishmentTypeClassification(false, true)));

        assertFalse(classifier.isBan(PunishmentTypeClassifier.ORDINAL_BLACKLIST));
        assertTrue(classifier.isMute(PunishmentTypeClassifier.ORDINAL_BLACKLIST));
    }

    @Test
    void aReplacedCustomBanTypeIsClassifiedAsABan() {
        classifier.replace(Collections.singletonMap(CUSTOM_BAN, new PunishmentTypeClassification(true, false)));

        assertTrue(classifier.isPopulated());
        assertTrue(classifier.isBan(CUSTOM_BAN));
        assertFalse(classifier.isMute(CUSTOM_BAN));
    }

    @Test
    void aTypeMissingFromTheNextReplaceIsGone() {
        Map<Integer, PunishmentTypeClassification> first = new HashMap<>();
        first.put(CUSTOM_BAN, new PunishmentTypeClassification(true, false));
        first.put(CUSTOM_MUTE, new PunishmentTypeClassification(false, true));
        classifier.replace(first);

        classifier.replace(Collections.singletonMap(CUSTOM_MUTE, new PunishmentTypeClassification(false, true)));

        assertFalse(classifier.isBan(CUSTOM_BAN));
        assertTrue(classifier.isMute(CUSTOM_MUTE));
    }

    @Test
    void laterChangesToTheGivenMapDoNotReachTheRegistry() {
        Map<Integer, PunishmentTypeClassification> types = new HashMap<>();
        types.put(CUSTOM_BAN, new PunishmentTypeClassification(true, false));
        classifier.replace(types);

        types.put(CUSTOM_MUTE, new PunishmentTypeClassification(false, true));
        types.remove(CUSTOM_BAN);

        assertTrue(classifier.isBan(CUSTOM_BAN));
        assertFalse(classifier.isMute(CUSTOM_MUTE));
    }

    @Test
    void administrativeOrdinalsKeepTheirDefaultsWhenNotReplaced() {
        classifier.replace(Collections.emptyMap());

        assertTrue(classifier.isBan(PunishmentTypeClassifier.ORDINAL_BLACKLIST));
        assertTrue(classifier.isMute(PunishmentTypeClassifier.ORDINAL_MUTE));
        assertTrue(classifier.isKick(PunishmentTypeClassifier.ORDINAL_KICK));
    }
}
