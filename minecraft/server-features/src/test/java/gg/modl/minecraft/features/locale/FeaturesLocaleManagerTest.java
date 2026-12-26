package gg.modl.minecraft.features.locale;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeaturesLocaleManagerTest {
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger("test"));

    @TempDir
    Path dataFolder;

    @Test
    void readsTheServerFeaturesSectionOfTheCoreLocale() {
        FeaturesLocaleManager manager = new FeaturesLocaleManager(new LocaleManager());

        assertEquals("§aTeleported to §fAlice§a.",
                manager.text("staff_mode.random_teleport.teleported", Collections.singletonMap("player", "Alice")).legacyText());
    }

    @Test
    void followsTheConfiguredLocale() throws IOException {
        write("config.yml", "locale: \"de_DE\"");

        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);

        assertEquals("§aDu wurdest aufgetaut.", manager.text("freeze.unfrozen").legacyText());
    }

    @Test
    void anOverrideFileReplacesOneMessageAndReloadsWithIt() throws IOException {
        write("config.yml", "locale: \"en_US\"");
        write("locale/en_US.yml", "server_features:", "  freeze:", "    unfrozen: \"&bYou may move again.\"");
        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);
        assertEquals("§bYou may move again.", manager.text("freeze.unfrozen").legacyText());
        assertEquals("§cTarget is no longer online.", manager.text("staff_mode.teleport.target_offline").legacyText());

        write("locale/en_US.yml", "server_features:", "  freeze:", "    unfrozen: \"&eFree.\"");
        manager.use(manager.loadReplacement());

        assertEquals("§eFree.", manager.text("freeze.unfrozen").legacyText());
    }

    @Test
    void aMalformedOverrideKeepsTheBundledMessagesWithOneWarning() throws IOException {
        write("config.yml", "locale: \"en_US\"");
        write("locale/en_US.yml", "server_features:", "  freeze:", "    unfrozen: [unclosed");
        List<String> warnings = new ArrayList<>();

        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, recording(warnings));

        assertEquals("§aYou have been unfrozen.", manager.text("freeze.unfrozen").legacyText());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("Ignoring "), warnings.get(0));
    }

    @Test
    void anUnbundledLocaleUsesTheEnglishTextsAndTheEnglishOverride() throws IOException {
        write("config.yml", "locale: \"xx_XX\"");
        write("locale/en_US.yml", "server_features:", "  freeze:", "    unfrozen: \"&bYou may move again.\"");
        write("locale/xx_XX.yml", "server_features:", "  freeze:", "    unfrozen: \"&cUnused.\"");

        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);

        assertEquals("§bYou may move again.", manager.text("freeze.unfrozen").legacyText());
    }

    @Test
    void aMemberReloadRereadsTheConfiguredLocale() throws IOException {
        write("config.yml", "locale: \"en_US\"");
        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);

        write("config.yml", "locale: \"de_DE\"");
        manager.use(manager.loadReplacement());

        assertEquals("§aDu wurdest aufgetaut.", manager.text("freeze.unfrozen").legacyText());
    }

    @Test
    void theStandaloneFeaturesReadTheCoreLocaleSoACoreReloadReachesThem() throws IOException {
        LocaleManager core = new LocaleManager("en_US", dataFolder.resolve("override.yml"));
        FeaturesLocaleManager manager = new FeaturesLocaleManager(core);
        assertEquals("§aYou have been unfrozen.", manager.text("freeze.unfrozen").legacyText());
        write("override.yml", "server_features:", "  freeze:", "    unfrozen: \"&eFree.\"");

        core.reloadLocale();

        assertEquals("§eFree.", manager.text("freeze.unfrozen").legacyText());
    }

    @Test
    void aMissingMessageShowsTheMissingLocaleMarker() {
        FeaturesLocaleManager manager = new FeaturesLocaleManager(new LocaleManager());

        assertTrue(manager.text("missing.message", Collections.emptyMap()).legacyText().contains("server_features.missing.message"));
    }

    @Test
    void aMissingMessageIsReportedOnce() {
        List<String> warnings = new ArrayList<>();
        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, recording(warnings));

        manager.text("missing.message");
        manager.text("missing.message");

        assertEquals(Collections.singletonList("Missing locale key 'server_features.missing.message' in locale 'en_US'"), warnings);
    }

    private static PluginLogger recording(List<String> warnings) {
        return new PluginLogger() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warning(String message) {
                warnings.add(message);
            }

            @Override
            public void severe(String message) {
            }
        };
    }

    private void write(String file, String... lines) throws IOException {
        Path target = dataFolder.resolve(file);
        Files.createDirectories(target.getParent());
        Files.write(target, String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }
}
