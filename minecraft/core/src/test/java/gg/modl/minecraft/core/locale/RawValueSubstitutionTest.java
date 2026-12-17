package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.text.ChatText;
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

        assertEquals("{target} hit Steve", locale.getMessage("test.hit", mapOf("player", "{target}", "target", "Steve")));
    }

    @Test
    void aPlaceholderValueIsShownLiterallyByGetMessage(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder, "line: '&7Reason: {reason}'");

        String shown = locale.getMessage("test.line", mapOf("reason", HOSTILE));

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

        String shown = locale.getMessageWithPlayerText("intercept_chat.format",
                mapOf(), mapOf("server", "lobby", "player", "Steve", "message", "&c<br>{player}"));

        assertEquals("§8[Intercept] [lobby] §fSteve: §7＆c<br>{player}", shown);
    }

    @Test
    void renderedValuesKeepTheirColorsWhileAmpersandCodesStayLiteral() {
        LocaleManager locale = new LocaleManager();

        String rendered = locale.getMessageWithPlayerText("intercept_chat.format",
                mapOf("player", "§aSteve"), mapOf("server", "lobby", "message", "<red>hi"));
        String ampersand = locale.getMessageWithPlayerText("intercept_chat.format",
                mapOf("player", "&aSteve"), mapOf("server", "lobby", "message", "hi"));

        assertEquals("§8[Intercept] [lobby] §aSteve: §7<red>hi", rendered);
        assertEquals("§8[Intercept] [lobby] §f＆aSteve: §7hi", ampersand);
    }

    @Test
    void onlyTheTemplatesEscapedNewlinesBecomeLineBreaks(@TempDir Path folder) throws IOException {
        LocaleManager locale = localeWith(folder, "lines: 'a\\nb {x}'");

        assertEquals("a\nb c\\nd", locale.getMessage("test.lines", mapOf("x", "c\\nd")));
    }

    @Test
    void placeholdersRenderWhileRawValuesStayLiteralInLinesAndLists(@TempDir Path folder) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "staff_text:", "  line: '&e{name}: &f{text}'", "  lines:", "    - '&e{name}'", "    - '&f{text}'");
        LocaleManager locale = new LocaleManager("en_US", override);

        assertEquals("§aAdmin: §f＆c<red>x",
                locale.getMessageWithRawValues("staff_text.line", mapOf("name", "§aAdmin"), mapOf("text", "&c<red>x")));
        assertEquals(Arrays.asList("§aAdmin", "§f＆c<red>x"),
                locale.getMessageListWithRawValues("staff_text.lines", mapOf("name", "§aAdmin"), mapOf("text", "&c<red>x")));
    }

    @Test
    void aGivenReasonIsRenderedLiterallyAndAMissingOneIsTheConfiguredDefault() {
        LocaleManager locale = new LocaleManager();

        assertEquals("＆cl＆lRED <red>mini</red>", locale.renderedReason("&c§l&lRED <red>mini</red>"));
        assertEquals(locale.getMessage("config.default_reason"), locale.renderedReason("  "));
        assertEquals(locale.getMessage("config.default_reason"), locale.renderedReason(null));
    }

    @Test
    void rawValuesStayLiteralWhileTheTemplateRendersItsOwnLinesAndColors(@TempDir Path folder) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "intercept_chat:", "  format: '&8[Intercept]\\n&7{message}'");
        LocaleManager locale = new LocaleManager("en_US", override);

        String shown = locale.getMessageWithRawValues("intercept_chat.format", mapOf("message", "&c<br>one\\ntwo"));

        assertEquals("§8[Intercept]\n§7＆c<br>one\\ntwo", shown);
    }

    private static LocaleManager localeWith(Path folder, String entry) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "test:", "  " + entry);
        return new LocaleManager("en_US", override);
    }
}
