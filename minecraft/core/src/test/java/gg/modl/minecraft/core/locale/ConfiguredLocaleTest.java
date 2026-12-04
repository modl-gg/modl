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

        assertEquals(new LocaleManager(ConfiguredLocale.FALLBACK_LOCALE).getMessage(KEY), locale.getMessage(KEY));
        assertEquals(Collections.singletonList("Unknown locale xx_XX, using en_US"), logger.warnings());
    }

    @Test
    void aBundledLocaleIsUsedWithoutAWarning() {
        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "de_DE", logger);

        assertEquals(new LocaleManager("de_DE").getMessage(KEY), locale.getMessage(KEY));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void anUnreadableOverrideIsIgnoredWithOneWarning() throws IOException {
        Path override = Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml");
        TempConfigs.write(override, "general:", "  player_not_found: [unclosed");

        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "en_US", logger);

        assertEquals(new LocaleManager("en_US").getMessage(KEY), locale.getMessage(KEY));
        assertEquals(1, logger.warnings().size());
        assertTrue(logger.warnings().get(0).startsWith("Ignoring " + override + " because it could not be read: "),
                logger.warnings().get(0));
    }

    @Test
    void aReadableOverrideIsMergedOverTheBundledMessages() throws IOException {
        TempConfigs.write(Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml"),
                "general:", "  player_not_found: \"Nobody here\"");

        LocaleManager locale = ConfiguredLocale.load(dataDirectory, "en_US", logger);

        assertTrue(locale.getMessage(KEY).contains("Nobody here"), locale.getMessage(KEY));
        assertEquals(new LocaleManager("en_US").getMessage("general.reloading"), locale.getMessage("general.reloading"));
        assertEquals(Collections.emptyList(), logger.warnings());
    }
}
