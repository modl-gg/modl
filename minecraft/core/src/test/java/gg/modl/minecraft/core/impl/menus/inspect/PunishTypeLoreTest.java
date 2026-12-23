package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.locale.LocaleManager;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishTypeLoreTest {
    private static final String CLICK_HINT = "{click-hint}";
    private final LocaleManager locale = new LocaleManager();

    @Test
    void aSingleSeverityTypeIsIssuedOnClick() {
        assertEquals(locale.text("menus.punish.click_to_issue").legacyText(), PunishTypeLore.clickHint(type(true, null, null), locale).legacyText());
    }

    @Test
    void aTypeWithSeveritiesAsksForTheSeverity() {
        assertEquals(locale.text("menus.punish.click_to_select_severity").legacyText(),
                PunishTypeLore.clickHint(type(false, null, null), locale).legacyText());
    }

    @Test
    void restrictionsUntilANameOrSkinChangeAreIssuedOnClick() {
        assertEquals("click_to_issue", PunishTypeLore.clickHintKey(type(null, true, null)));
        assertEquals("click_to_issue", PunishTypeLore.clickHintKey(type(null, null, true)));
        assertEquals("click_to_select_severity", PunishTypeLore.clickHintKey(type(null, null, null)));
    }

    @Test
    void thePackagedTemplateOptsIntoTheHintSoOlderFilesKeepTheirOwnText() throws IOException {
        Map<String, Object> slots = packagedPunishGui();
        int described = 0;
        for (Object slot : slots.values()) {
            Object description = ((Map<?, ?>) slot).get("description");
            if (!(description instanceof List)) continue;
            List<?> lines = (List<?>) description;
            described++;
            assertEquals(CLICK_HINT, lines.get(lines.size() - 1));
            assertEquals(1, Collections.frequency(lines, CLICK_HINT));
        }
        assertTrue(described > 0);
    }

    @Test
    void offenderLevelLinesComeFromTheLocale() {
        assertEquals(locale.text("menus.punish.social_offender_level", mapOf("status", "Low")).legacyText(),
                PunishTypeLore.socialStatusLine("Low", locale).legacyText());
        assertEquals(locale.text("menus.punish.gameplay_offender_level", mapOf("status", "Habitual")).legacyText(),
                PunishTypeLore.gameplayStatusLine("Habitual", locale).legacyText());
    }

    private static Map<String, Object> packagedPunishGui() throws IOException {
        try (InputStream in = PunishTypeLoreTest.class.getClassLoader().getResourceAsStream("punish_gui.yml")) {
            assertNotNull(in);
            return new Yaml().load(in);
        }
    }

    private static PunishmentTypeData type(Boolean singleSeverity, Boolean untilUsernameChange, Boolean untilSkinChange) {
        return new PunishmentTypeData("Type", "GAMEPLAY", "", "", null, null, null, null, null,
                singleSeverity, untilSkinChange, untilUsernameChange, 1, 12, true, VoiceScope.UNKNOWN);
    }
}
