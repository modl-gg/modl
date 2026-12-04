package gg.modl.minecraft.core.config.yaml;

import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreConfigBootstrapTest {

    private static final PluginLogger LOGGER = new PluginLogger() {
        @Override public void info(String message) {}
        @Override public void warning(String message) {}
        @Override public void severe(String message) {}
    };

    @TempDir
    Path dataFolder;

    @Test
    void aSparseLocaleOverrideStaysAsTheOwnerWroteIt() throws IOException {
        Path override = dataFolder.resolve("locale").resolve("de_DE.yml");
        Files.createDirectories(override.getParent());
        byte[] written = """
                messages:
                  no_permission: "&cKeine Berechtigung"
                  player_not_found: "&cSpieler nicht gefunden"
                """.getBytes(StandardCharsets.UTF_8);
        Files.write(override, written);

        CoreConfigBootstrap.updateRuntimeConfigs(dataFolder, LOGGER);

        assertArrayEquals(written, Files.readAllBytes(override));
        assertFalse(Files.exists(dataFolder.resolve("locale").resolve("de_DE.yml.bak")));
    }

    @Test
    void aMissingDataFolderGetsThePackagedConfig() throws IOException {
        Path missingFolder = dataFolder.resolve("plugins").resolve("modl");

        CoreConfigBootstrap.updateRuntimeConfigs(missingFolder, LOGGER);

        assertEquals(CoreManagedConfigs.CONFIG.readPackagedDefault(),
                new String(Files.readAllBytes(missingFolder.resolve("config.yml")), StandardCharsets.UTF_8));
    }

    @Test
    void anOwnerValueInAnExistingConfigIsKept() throws IOException {
        Files.write(dataFolder.resolve("config.yml"), "debug: true\n".getBytes(StandardCharsets.UTF_8));

        CoreConfigBootstrap.updateRuntimeConfigs(dataFolder, LOGGER);

        Map<?, ?> updated = new Yaml().load(
                new String(Files.readAllBytes(dataFolder.resolve("config.yml")), StandardCharsets.UTF_8));
        assertEquals(true, updated.get("debug"));
        assertEquals("en_US", updated.get("locale"));
    }

    @Test
    void noLocaleFileIsWritten() {
        CoreConfigBootstrap.updateRuntimeConfigs(dataFolder, LOGGER);

        assertTrue(Files.exists(dataFolder.resolve("config.yml")));
        assertFalse(Files.exists(dataFolder.resolve("locale").resolve("en_US.yml")));
    }
}
