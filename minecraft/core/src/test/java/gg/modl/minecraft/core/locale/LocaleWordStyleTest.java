package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.text.NamedColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LocaleWordStyleTest {
    private static final long TWO_HOURS = 2 * 60 * 60 * 1000L;

    @TempDir
    Path directory;

    @Test
    void reusedLocaleWordsKeepTheOwnersColor() throws IOException {
        LocaleManager locale = localeWith(
                "general:",
                "  unknown: \"&dMystery\"",
                "  staff: \"&bTeam\"",
                "punishment_words:",
                "  duration_permanent: \"&5forever\"",
                "test:",
                "  line: \"&7{a} {b} {c}\"");

        String line = locale.text("test.line", mapOf(
                "a", locale.unknownWord(),
                "b", locale.staffWord(),
                "c", locale.permanentDurationWord())).legacyText();

        assertEquals(NamedColor.LIGHT_PURPLE.legacy() + "Mystery "
                + NamedColor.AQUA.legacy() + "Team "
                + NamedColor.DARK_PURPLE.legacy() + "forever", line);
    }

    @Test
    void aFormattedDurationKeepsTheUnitColor() {
        LocaleManager locale = new LocaleManager();
        locale.setConfigValues(new HashMap<>(mapOf("duration_format", mapOf("hours", "&e{hours}h"))));

        assertEquals(NamedColor.YELLOW.legacy() + "2h", locale.formatSpan(TWO_HOURS).legacyText());
    }

    private LocaleManager localeWith(String... lines) throws IOException {
        Path file = directory.resolve("en_US.yml");
        Files.write(file, Arrays.asList(lines), StandardCharsets.UTF_8);
        return new LocaleManager("en_US", file);
    }
}
