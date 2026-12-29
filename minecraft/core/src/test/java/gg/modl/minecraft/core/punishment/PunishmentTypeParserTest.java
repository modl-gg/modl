package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentTypeClassification;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.RegistryPunishmentTypeClassifier;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentTypeParserTest {
    private static final int CHAT_ABUSE = 6, CHEATING = 7, NAME_BAN = 8, NOTE_ONLY = 9;
    private static final PunishmentTypeClassification BAN = new PunishmentTypeClassification(true, false),
            MUTE = new PunishmentTypeClassification(false, true), NEITHER = new PunishmentTypeClassification(false, false);

    @Test
    void theMapHoldsTheAdministrativeTypes() {
        Map<Integer, PunishmentTypeClassification> classifications = PunishmentTypeParser.classify(Collections.emptyList());

        assertEquals(NEITHER, classifications.get(PunishmentTypeClassifier.ORDINAL_KICK));
        assertEquals(MUTE, classifications.get(PunishmentTypeClassifier.ORDINAL_MUTE));
        assertEquals(BAN, classifications.get(PunishmentTypeClassifier.ORDINAL_BAN));
        assertEquals(BAN, classifications.get(PunishmentTypeClassifier.ORDINAL_SECURITY_BAN));
        assertEquals(BAN, classifications.get(PunishmentTypeClassifier.ORDINAL_LINKED_BAN));
        assertEquals(BAN, classifications.get(PunishmentTypeClassifier.ORDINAL_BLACKLIST));
        assertEquals(6, classifications.size());
    }

    @Test
    void customTypesAreClassifiedFromTheirDurations() {
        Map<Integer, PunishmentTypeClassification> classifications = PunishmentTypeParser.classify(Arrays.asList(
                type(CHAT_ABUSE, durations("mute"), null),
                type(CHEATING, durations("ban"), null),
                type(NAME_BAN, null, true),
                type(NOTE_ONLY, null, null)));

        assertEquals(MUTE, classifications.get(CHAT_ABUSE));
        assertEquals(BAN, classifications.get(CHEATING));
        assertEquals(BAN, classifications.get(NAME_BAN));
        assertEquals(NEITHER, classifications.get(NOTE_ONLY));
    }

    @Test
    void aSingleSeverityTypeIsClassifiedFromItsRegularDurations() {
        Map<Integer, PunishmentTypeClassification> classifications = PunishmentTypeParser.classify(Arrays.asList(
                singleSeverity(CHAT_ABUSE, "mute"), singleSeverity(CHEATING, "ban")));

        assertEquals(MUTE, classifications.get(CHAT_ABUSE));
        assertEquals(BAN, classifications.get(CHEATING));
    }

    @Test
    void anAdministrativeOrdinalInTheListDoesNotOverrideItsClassification() {
        Map<Integer, PunishmentTypeClassification> classifications = PunishmentTypeParser.classify(
                Collections.singletonList(type(PunishmentTypeClassifier.ORDINAL_BAN, durations("mute"), null)));

        assertEquals(BAN, classifications.get(PunishmentTypeClassifier.ORDINAL_BAN));
    }

    @Test
    void populatePublishesTheWholeListAtOnce() {
        RegistryPunishmentTypeClassifier classifier = new RegistryPunishmentTypeClassifier();

        PunishmentTypeParser.populate(classifier, Collections.singletonList(type(CHEATING, durations("ban"), null)));
        PunishmentTypeParser.populate(classifier, Collections.singletonList(type(CHAT_ABUSE, durations("mute"), null)));

        assertTrue(classifier.isPopulated());
        assertFalse(classifier.isBan(CHEATING));
        assertTrue(classifier.isMute(CHAT_ABUSE));
    }

    private static PunishmentTypesResponse.PunishmentTypeData singleSeverity(int ordinal, String kind) {
        return new PunishmentTypesResponse.PunishmentTypeData("Type " + ordinal, "GAMEPLAY", "", "", durations(kind), null,
                null, null, null, true, null, null, ordinal, ordinal, true, null, false);
    }

    private static Map<String, Object> durations(String kind) {
        Map<String, Object> detail = new HashMap<>();
        detail.put("type", "permanent_" + kind);
        Map<String, Object> offense = new HashMap<>();
        offense.put("first", detail);
        Map<String, Object> severity = new HashMap<>();
        severity.put("regular", offense);
        return severity;
    }

    private static PunishmentTypesResponse.PunishmentTypeData type(int ordinal, @Nullable Object durations,
                                                                   @Nullable Boolean untilSkinChange) {
        return new PunishmentTypesResponse.PunishmentTypeData("Type " + ordinal, "GAMEPLAY", "", "", durations, null,
                null, null, null, null, untilSkinChange, null, ordinal, ordinal, true, null, false);
    }
}
