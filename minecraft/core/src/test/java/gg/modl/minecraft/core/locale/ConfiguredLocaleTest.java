package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfiguredLocaleTest {
    private static final String KEY = "general.player_not_found";

    @TempDir
    Path dataDirectory;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void anUnknownLocaleFallsBackToEnglishWithOneWarning() {
        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "xx_XX", logger);

        assertEquals(new LocaleManager(ConfiguredLocale.FALLBACK_LOCALE).text(KEY).legacyText(), locale.text(KEY).legacyText());
        assertEquals(Collections.singletonList("Unknown locale xx_XX, using en_US"), logger.warnings());
    }

    @Test
    void aBundledLocaleIsUsedWithoutAWarning() {
        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "de_DE", logger);

        assertEquals(new LocaleManager("de_DE").text(KEY).legacyText(), locale.text(KEY).legacyText());
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void anUnreadableOverrideIsIgnoredWithOneWarning() throws IOException {
        Path override = Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml");
        TempConfigs.write(override, "general:", "  player_not_found: [unclosed");

        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "en_US", logger);

        assertEquals(new LocaleManager("en_US").text(KEY).legacyText(), locale.text(KEY).legacyText());
        assertEquals(1, logger.warnings().size());
        assertTrue(logger.warnings().get(0).startsWith("Ignoring " + override + " because it could not be read: "),
                logger.warnings().get(0));
    }

    @Test
    void anOverrideThatIsRepairedAfterAFailedStartIsReadByTheNextReload() throws IOException {
        Path override = Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml");
        TempConfigs.write(override, "general:", "  player_not_found: [unclosed");
        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "en_US", logger);

        TempConfigs.write(override, "general:", "  player_not_found: \"Nobody here\"");
        locale.reloadLocale();

        assertEquals("Nobody here", locale.text(KEY).plainText());
    }

    @Test
    void aFileThatHoldsNoSectionIsIgnoredWithItsReason() throws IOException {
        Path override = Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml");
        TempConfigs.write(override, "- one", "- two");

        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "en_US", logger);

        assertEquals(new LocaleManager("en_US").text(KEY), locale.text(KEY));
        assertEquals(Collections.singletonList("Ignoring " + override
                + " because it could not be read: the texts must be a section"), logger.warnings());
    }

    @Test
    void aKeyOfTheWrongFormIsReportedToTheConsole() throws IOException {
        Path override = Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml");
        TempConfigs.write(override, "general: text");

        ConfiguredLocale.load(dataDirectory, "en_US", logger);

        assertEquals(Collections.singletonList("general in " + override
                + " has the wrong form (a section where a text belongs, or the reverse); using the bundled text."), logger.warnings());
    }

    @Test
    void aReadableOverrideIsMergedOverTheBundledMessages() throws IOException {
        TempConfigs.write(Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml"),
                "general:", "  player_not_found: \"Nobody here\"");

        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "en_US", logger);

        assertTrue(locale.text(KEY).legacyText().contains("Nobody here"), locale.text(KEY).legacyText());
        assertEquals(new LocaleManager("en_US").text("general.reloading").legacyText(), locale.text("general.reloading").legacyText());
        assertEquals(Collections.emptyList(), logger.warnings());
    }
}
