package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.Placeholders;
import gg.modl.minecraft.core.text.TextRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RawValueSubstitutionTest {
    private static final String HOSTILE = "<click:run_command:/op x>&cfree <red>now";

    @Test
    void aValueNamingAnotherPlaceholderStaysLiteral() {
        assertEquals("{b} {a}", Placeholders.substitute("{a} {b}", mapOf("a", "{b}", "b", "{a}")));
    }

    @Test
    void placeholdersWithoutAValueAndSpecialCharactersAreKept() {
        assertEquals("$1\\ {other}", Placeholders.substitute("{a} {other}", mapOf("a", "$1\\")));
    }

    @Test
    void appliedPlaceholdersAreNeverSubstitutedAgain(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder, "hit: '{player} hit {target}'");

        assertEquals("{target} hit Steve", locale.text("test.hit", mapOf("player", "{target}", "target", "Steve")).legacyText());
    }

    @Test
    void aPlaceholderValueIsShownLiterallyByGetMessage(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder, "line: '&7Reason: {reason}'");

        String shown = locale.text("test.line", mapOf("reason", HOSTILE)).legacyText();

        assertEquals("\u00a77Reason: <click:run_command:/op x>\uff06cfree <red>now", shown);
        assertEquals("Reason: " + HOSTILE, ChatText.fromLegacy(shown).plainText().replace('\uff06', '&'));
        assertTrue(ChatText.fromLegacy(shown).runs().stream().allMatch(run -> run.click() == null));
    }

    @Test
    void aPlaceholderValueIsShownLiterallyByText(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder,
                "line: '<gray>Reason: <click:suggest_command:\"/note {player} \">{reason}</click>'");

        ChatText shown = locale.text("test.line", mapOf("reason", HOSTILE, "player", "<red>Steve"));

        assertEquals("Reason: " + HOSTILE, shown.plainText());
        TextRun reason = shown.runs().get(1);
        assertEquals(HOSTILE, reason.text());
        assertEquals("/note <red>Steve ", reason.click().value());
        assertNull(shown.runs().get(0).click());
    }

    @Test
    void playerTextKeepsTheTemplateColorsAndStaysInert() {
        LocaleManager locale = new LocaleManager();

        String shown = locale.text("intercept_chat.format", mapOf("server", "lobby", "player", "Steve", "message", "&c<br>{player}")).legacyText();

        assertEquals("§8[Intercept] [lobby] §fSteve: §7＆c<br>{player}", shown);
    }

    @Test
    void aStringValueNeverChangesColorsEvenWithSectionCodes() {
        LocaleManager locale = new LocaleManager();

        String section = locale.text("intercept_chat.format", mapOf("player", "\u00a7aSteve", "server", "lobby", "message", "\u00a7l<red>hi")).legacyText();
        String ampersand = locale.text("intercept_chat.format", mapOf("player", "&aSteve", "server", "lobby", "message", "hi")).legacyText();

        assertEquals("\u00a78[Intercept] [lobby] \u00a7fSteve: \u00a77<red>hi", section);
        assertEquals("\u00a78[Intercept] [lobby] \u00a7f\uff06aSteve: \u00a77hi", ampersand);
    }

    @Test
    void aRenderedValueKeepsItsStyles() {
        LocaleManager locale = new LocaleManager();

        String shown = locale.text("intercept_chat.format", mapOf("player", ChatText.literal("Steve").colored(NamedColor.GREEN),
                "server", "lobby", "message", "hi")).legacyText();

        assertEquals("\u00a78[Intercept] [lobby] \u00a7aSteve: \u00a77hi", shown);
    }

    @Test
    void aColorMarkColorsTheValueThatFollowsIt(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder, "line: '&7{color}{name} &7online'");

        ChatText shown = locale.text("test.line", mapOf("color", ChatText.colorMark(NamedColor.RED), "name", "\u00a7aSteve"));

        assertEquals("Steve online", shown.plainText());
        TextRun name = shown.runs().stream().filter(run -> run.text().contains("Steve")).findFirst().orElseThrow();
        assertEquals(NamedColor.RED.rgb(), name.style().color().rgb());
    }

    @Test
    void onlyTheTemplatesEscapedNewlinesBecomeLineBreaks(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder, "lines: 'a\\nb {x}'");

        assertEquals("a\nb c\\nd", locale.text("test.lines", mapOf("x", "c\\nd")).legacyText());
    }

    @Test
    void placeholdersRenderWhileRawValuesStayLiteralInLinesAndLists(@TempDir Path folder) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "staff_text:", "  line: '&e{name}: &f{text}'", "  lines:", "    - '&e{name}'", "    - '&f{text}'");
        LocaleManager locale = new LocaleManager("en_US", override);

        ChatText admin = ChatText.literal("Admin").colored(NamedColor.GREEN);

        assertEquals("\u00a7aAdmin: \u00a7f\uff06c<red>x",
                locale.text("staff_text.line", mapOf("name", admin, "text", "&c\u00a7l<red>x")).legacyText());
        assertEquals(Arrays.asList("\u00a7aAdmin", "\u00a7f\uff06c<red>x"),
                LegacyLines.of(locale.textLines("staff_text.lines", mapOf("name", admin, "text", "&c\u00a7l<red>x"))));
    }

    @Test
    void aGivenReasonIsRenderedLiterallyAndAMissingOneIsTheConfiguredDefault() {
        LocaleManager locale = new LocaleManager();

        assertEquals("\uff06c\uff06lRED <red>mini</red>", locale.renderedReason("&c\u00a7l&lRED <red>mini</red>").legacyText());
        assertEquals(locale.text("config.default_reason"), locale.renderedReason("  "));
        assertEquals(locale.text("config.default_reason"), locale.renderedReason(null));
    }

    @Test
    void rawValuesStayLiteralWhileTheTemplateRendersItsOwnLinesAndColors(@TempDir Path folder) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "intercept_chat:", "  format: '&8[Intercept]\\n&7{message}'");
        LocaleManager locale = new LocaleManager("en_US", override);

        String shown = locale.text("intercept_chat.format", mapOf("message", "&c<br>one\\ntwo")).legacyText();

        assertEquals("§8[Intercept]\n§7＆c<br>one\\ntwo", shown);
    }

    private static LocaleManager localeWith(Path folder, String entry) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "test:", "  " + entry);
        return new LocaleManager("en_US", override);
    }
}
