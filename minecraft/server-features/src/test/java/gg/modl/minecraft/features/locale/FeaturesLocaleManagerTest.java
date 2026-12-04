package gg.modl.minecraft.features.locale;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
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

        assertEquals("<green>Teleported to <white>Alice<green>.",
                manager.getMessage("staff_mode.random_teleport.teleported", Collections.singletonMap("player", "Alice")));
    }

    @Test
    void followsTheConfiguredLocale() throws IOException {
        write("config.yml", "locale: \"de_DE\"");

        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);

        assertEquals("<green>Du wurdest aufgetaut.", manager.getMessage("freeze.unfrozen"));
    }

    @Test
    void anOverrideFileReplacesOneMessageAndReloadsWithIt() throws IOException {
        write("config.yml", "locale: \"en_US\"");
        write("locale/en_US.yml", "server_features:", "  freeze:", "    unfrozen: \"<aqua>You may move again.\"");
        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);
        assertEquals("<aqua>You may move again.", manager.getMessage("freeze.unfrozen"));
        assertEquals("<red>Target is no longer online.", manager.getMessage("staff_mode.teleport.target_offline"));

        write("locale/en_US.yml", "server_features:", "  freeze:", "    unfrozen: \"<yellow>Free.\"");
        manager.reload();

        assertEquals("<yellow>Free.", manager.getMessage("freeze.unfrozen"));
    }

    @Test
    void aMemberReloadRereadsTheConfiguredLocale() throws IOException {
        write("config.yml", "locale: \"en_US\"");
        FeaturesLocaleManager manager = FeaturesLocaleManager.forDataFolder(dataFolder, LOGGER);

        write("config.yml", "locale: \"de_DE\"");
        manager.reload();

        assertEquals("<green>Du wurdest aufgetaut.", manager.getMessage("freeze.unfrozen"));
    }

    @Test
    void theStandaloneFeaturesReadTheCoreLocaleSoACoreReloadReachesThem() throws IOException {
        LocaleManager core = new LocaleManager();
        FeaturesLocaleManager manager = new FeaturesLocaleManager(core);
        write("override.yml", "server_features:", "  freeze:", "    unfrozen: \"<yellow>Free.\"");

        core.loadFromFile(dataFolder.resolve("override.yml"));

        assertEquals("<yellow>Free.", manager.getMessage("freeze.unfrozen"));
    }

    @Test
    void aMissingMessageShowsTheMissingLocaleMarker() {
        FeaturesLocaleManager manager = new FeaturesLocaleManager(new LocaleManager());

        assertTrue(manager.getMessage("missing.message", Collections.emptyMap()).contains("server_features.missing.message"));
    }

    private void write(String file, String... lines) throws IOException {
        Path target = dataFolder.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, String.join("\n", lines));
    }
}
