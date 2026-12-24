package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModificationLinesTest {
    private static final List<String> LOCALES = Arrays.asList("de_DE", "en_US", "es_ES", "fr_FR", "hi_IN", "it_IT",
            "ja_JP", "nl_NL", "pt_BR", "ru_RU", "zh_CN");
    private static final Instant CHANGED = Instant.parse("2026-04-21T01:36:48Z");

    private final LocaleManager locale = new LocaleManager();

    @Test
    void aStaffModificationNamesItsIssuerTypeAndReason() {
        Modification change = new Modification(Modification.Type.APPEAL_DURATION_CHANGE, "Senior Mod", CHANGED,
                3_600_000L, "Shortened after appeal", "staff-1", "ticket-9");

        List<String> lines = plain(ModificationLines.of(locale, Collections.singletonList(change)));

        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("Senior Mod"), lines.get(0));
        assertTrue(lines.get(0).contains("Duration changed on appeal"), lines.get(0));
        assertTrue(lines.get(0).contains(locale.formatDate(CHANGED).plainText()), lines.get(0));
        assertTrue(lines.get(1).contains("Shortened after appeal"), lines.get(1));
    }

    @Test
    void anAccountModificationShowsOnlyItsDateAndType() {
        Modification pardon = new Modification(Modification.Type.MANUAL_PARDON, null, CHANGED, null);

        List<String> lines = plain(ModificationLines.of(locale, Collections.singletonList(pardon)));

        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("Pardoned"), lines.get(0));
        assertFalse(lines.get(0).contains(locale.unknownWord().plainText()), lines.get(0));
    }

    @Test
    void aReasonCannotCarryColorCodes() {
        Modification pardon = new Modification(Modification.Type.MANUAL_PARDON, "Mod", CHANGED, null, "&kHidden",
                null, null);

        String reasonLine = ModificationLines.of(locale, Collections.singletonList(pardon)).get(1).legacyText();

        assertFalse(reasonLine.contains("\u00a7k"), reasonLine);
    }

    @Test
    void everyModificationTypeIsLabelledInEveryBundledLocale() {
        for (String localeName : LOCALES) {
            LocaleManager bundled = new LocaleManager(localeName);
            assertTrue(bundled.hasMessage("punishment_modifications.line"), localeName);
            assertTrue(bundled.hasMessage("punishment_modifications.line_without_issuer"), localeName);
            assertTrue(bundled.hasMessage("punishment_modifications.reason"), localeName);
            for (Modification.Type type : Modification.Type.values()) {
                assertTrue(bundled.hasMessage("punishment_modifications.types." + type.name().toLowerCase(Locale.ROOT)),
                        localeName + " " + type);
            }
        }
    }

    @Test
    void everyModificationTypeTheBackendRecordsIsKnown() {
        assertEquals(new HashSet<>(Arrays.asList("MANUAL_PARDON", "APPEAL_ACCEPT", "APPEAL_REJECT", "APPEAL_DURATION_CHANGE",
                "SYSTEM_PARDON", "MANUAL_DURATION_CHANGE", "ROLLBACK", "SET_ALT_BLOCKING_TRUE", "SET_ALT_BLOCKING_FALSE",
                "SET_WIPING_TRUE", "SET_WIPING_FALSE", "AUTOMATED_CONFIRMED", "SET_VOICE_MUTE_TRUE", "SET_VOICE_MUTE_FALSE")),
                Arrays.stream(Modification.Type.values()).map(Enum::name).collect(Collectors.toSet()));
    }

    private static List<String> plain(List<ChatText> lines) {
        List<String> plain = new ArrayList<>();
        for (ChatText line : lines) plain.add(line.plainText());
        return plain;
    }
}
