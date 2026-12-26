package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.support.BundledLocales;
import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocaleManagerTest {
    private static final String KEY = "general.unknown";
    private static final Pattern COLOR_CODE = Pattern.compile("&[0-9a-fk-or]");
    private static final Pattern LITERAL_COMMAND =
            Pattern.compile("(?<![\\w/:.-])/(?:modl|pardon|chat|verify|target|replay)(?![\\w-])");

    private final List<String> warnings = new ArrayList<>();

    @TempDir
    Path folder;

    @Test
    void anOverrideFileCreatedAfterStartIsReadOnReload() throws IOException {
        Path override = folder.resolve("en_US.yml");
        LocaleManager locale = new LocaleManager("en_US", override);
        String bundled = locale.text(KEY).legacyText();

        TempConfigs.write(override, "general:", "  unknown: \"&dNobody knows\"");
        locale.reloadLocale();
        assertEquals("§dNobody knows", locale.text(KEY).legacyText());

        Files.delete(override);
        locale.reloadLocale();
        assertEquals(bundled, locale.text(KEY).legacyText());
    }

    @Test
    void aCachedTemplateRendersEachCallWithItsOwnValues() throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "general:", "  unknown: \"&7Hello {name}\"");
        LocaleManager locale = new LocaleManager("en_US", override);

        assertEquals("\u00a77Hello Alex", locale.text(KEY, mapOf("name", "Alex")).legacyText());
        assertEquals("\u00a77Hello Sam", locale.text(KEY, mapOf("name", "Sam")).legacyText());
        assertEquals("\u00a77Hello {name}", locale.text(KEY).legacyText());
    }

    @Test
    void numericAndEmptyListItemsOfAnOverrideRenderAsText() throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "standing_gui:", "  social_status:", "    description:", "      Low:",
                "        - 5", "        - ", "        - \"&7Fine\"");
        LocaleManager locale = new LocaleManager("en_US", override);

        List<String> lines = locale.textLines("standing_gui.social_status.description.Low").stream()
                .map(ChatText::legacyText).collect(Collectors.toList());

        assertEquals(Arrays.asList("5", "", "\u00a77Fine"), lines);
    }

    @Test
    void onlyBundledLocalesAreReportedAsBundled() {
        assertTrue(LocaleManager.isBundled("en_US"));
        assertFalse(LocaleManager.isBundled("xx_XX"));
    }

    @Test
    void textIsFoundWhetherItIsWrittenAsOneTextOrAsAList() {
        LocaleManager locale = new LocaleManager();

        assertTrue(locale.hasMessageList("standing_gui.social_status.description.Low"));
        assertTrue(locale.hasMessage("standing_gui.social_status.description.Low"));
        assertTrue(locale.hasMessageList(KEY));
        assertTrue(locale.hasMessage(KEY));
        assertFalse(locale.hasMessageList("standing_gui.social_status.description.Unknown"));
        assertFalse(locale.hasMessage("standing_gui.social_status.description"));
        assertFalse(locale.hasMessageList("standing_gui.social_status.description"));
    }

    @Test
    void aListInPlaceOfATextIsReadAsItsLines() throws IOException {
        LocaleManager locale = withOverride("general:", "  unknown:", "    - \"&7Nobody\"", "    - \"&7knows\"");

        assertEquals("Nobody\nknows", locale.text(KEY).plainText());
        assertEquals(Collections.emptyList(), warnings);
    }

    @Test
    void aTextInPlaceOfAListIsReadAsItsLines() throws IOException {
        LocaleManager locale = withOverride("standing_gui:", "  social_status:", "    description:",
                "      Low: \"&7Fine\\nVery fine\"");

        assertEquals(Arrays.asList("Fine", "Very fine"),
                locale.textLines("standing_gui.social_status.description.Low").stream()
                        .map(ChatText::plainText).collect(Collectors.toList()));
        assertEquals(Collections.emptyList(), warnings);
    }

    @Test
    void aKeyOfTheWrongFormKeepsTheBundledTextAndIsReportedAtStartAndOnReload() throws IOException {
        LocaleManager locale = withOverride("general: nothing", "command_sources:", "  command_blocks_off:", "    text: \"no\"");
        Path file = folder.resolve("en_US.yml");
        List<String> expected = Arrays.asList(
                "general in " + file + " has the wrong form (a section where a text belongs, or the reverse); using the bundled text.",
                "command_sources.command_blocks_off in " + file
                        + " has the wrong form (a section where a text belongs, or the reverse); using the bundled text.");

        assertEquals(expected, warnings);
        assertEquals(new LocaleManager().text(KEY), locale.text(KEY));
        assertEquals(new LocaleManager().text("command_sources.command_blocks_off"), locale.text("command_sources.command_blocks_off"));

        warnings.clear();
        locale.reloadLocale();
        assertEquals(expected, warnings);
    }

    @Test
    void aMissingKeyIsReportedOnceUntilTheNextReload() throws IOException {
        LocaleManager locale = withOverride("general:", "  unknown: \"&7Nobody\"");

        locale.text("general.not_there");
        locale.textLines("general.not_there");
        assertEquals(Collections.singletonList("Missing locale key 'general.not_there' in locale 'en_US'"), warnings);

        locale.reloadLocale();
        locale.text("general.not_there");
        assertEquals(2, warnings.size());
    }

    @Test
    void commandPlaceholdersShowTheConfiguredNamesAndTheKeyUntilThen() throws IOException {
        LocaleManager locale = withOverride("general:",
                "  unknown: \"Run /{command_modl} reload or /{command_pardon} {id}\"");

        assertEquals("Run /modl reload or /pardon 7", locale.text(KEY, mapOf("id", "7")).plainText());

        locale.setCommandNames(key -> "modl".equals(key) ? "panel$1" : key);
        assertEquals("Run /panel$1 reload or /pardon 7", locale.text(KEY, mapOf("id", "7")).plainText());
    }

    @Test
    void noBundledTextNamesARenamableCommandLiterally() {
        List<String> literal = new ArrayList<>();
        for (String name : BundledLocales.names()) {
            Object texts = new Yaml().load(LocaleManager.class.getResourceAsStream(LocaleManager.bundledResource(name)));
            collectLiteralCommands(name, texts, literal);
        }

        assertEquals(Collections.emptyList(), literal);
    }

    private static void collectLiteralCommands(String path, Object value, List<String> found) {
        if (value instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                collectLiteralCommands(path + "." + entry.getKey(), entry.getValue(), found);
            }
        } else if (value instanceof List) {
            for (Object item : (List<?>) value) collectLiteralCommands(path, item, found);
        } else if (LITERAL_COMMAND.matcher(COLOR_CODE.matcher(String.valueOf(value)).replaceAll(" ")).find()) {
            found.add(path + ": " + value);
        }
    }

    private LocaleManager withOverride(String... lines) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, lines);
        return new LocaleManager("en_US", override, warnings::add);
    }
}
