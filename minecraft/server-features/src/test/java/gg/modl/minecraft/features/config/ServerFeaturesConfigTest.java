package gg.modl.minecraft.features.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.yaml.snakeyaml.Yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ServerFeaturesConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void replayAndAnticheatSettingsLiveInThePanelNotInTheFile() throws IOException {
        Map<String, Object> defaults = loadClasspathServerFeaturesConfig();

        for (String key : defaults.keySet()) {
            assertFalse(key.startsWith("replay-") || key.startsWith("anticheat-"), key + " belongs to the panel settings");
        }
    }

    @Test
    void reloadReportsRestartRequiredSettingsWithoutApplyingThem() {
        ServerFeaturesConfig current = ServerFeaturesConfig.builder().build();
        ServerFeaturesConfig reloaded = ServerFeaturesConfig.builder()
                .serverName("Hub")
                .build();

        assertEquals(Arrays.asList("server-name"), current.settingsNeedingRestart(reloaded));

        current.applyReloadableSettings(reloaded);

        assertEquals("", current.getServerName());
    }

    @Test
    void everyFileSettingIsEitherAppliedOnReloadOrReportedAsRestartRequired() throws IOException {
        Map<String, Object> packaged = loadClasspathServerFeaturesConfig();
        Map<String, Object> changedFile = fullyChangedFile();
        assertEquals(packaged.keySet(), changedFile.keySet(), "every setting of server-features.yml needs a changed value here");

        ServerFeaturesConfig current = ServerFeaturesConfig.load(writtenConfig("defaults", packaged));
        ServerFeaturesConfig reloaded = ServerFeaturesConfig.load(writtenConfig("changed", changedFile));
        Map<String, Object> defaults = settings(current);
        Map<String, Object> changed = settings(reloaded);
        assertEquals(packaged.keySet(), changed.keySet(), "every setting of server-features.yml needs a getter here");

        List<String> restartRequired = current.settingsNeedingRestart(reloaded);
        current.applyReloadableSettings(reloaded);
        Map<String, Object> applied = settings(current);

        for (String key : changed.keySet()) {
            assertNotEquals(defaults.get(key), changed.get(key),
                    key + " must differ from its default for this test to cover it");
            if (restartRequired.contains(key)) {
                assertEquals(defaults.get(key), applied.get(key), key + " is restart-required but was applied live");
            } else {
                assertEquals(changed.get(key), applied.get(key), key + " is neither applied nor restart-required");
            }
        }
    }

    private Path writtenConfig(String directoryName, Map<String, Object> content) throws IOException {
        Path dir = Files.createDirectories(tempDir.resolve(directoryName));
        Files.write(dir.resolve("server-features.yml"), new Yaml().dump(content).getBytes(StandardCharsets.UTF_8));
        return dir;
    }

    private static Map<String, Object> settings(ServerFeaturesConfig config) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("stat-wipe-commands", config.getStatWipeCommands());
        settings.put("server-name", config.getServerName());
        settings.put("debug", config.isDebug());
        settings.put("report-cooldown", config.getReportCooldown());
        settings.put("report-violation-threshold", config.getReportViolationThresholds());
        return settings;
    }

    private static Map<String, Object> fullyChangedFile() {
        Map<String, Integer> thresholds = new LinkedHashMap<>();
        thresholds.put("default", 3);
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("stat-wipe-commands", Arrays.asList("wipe {player}"));
        file.put("server-name", "Hub");
        file.put("debug", true);
        file.put("report-cooldown", 5);
        file.put("report-violation-threshold", thresholds);
        return file;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadClasspathServerFeaturesConfig() throws IOException {
        try (InputStream input = ServerFeaturesConfigTest.class.getResourceAsStream("/server-features.yml")) {
            assertNotNull(input);
            return (Map<String, Object>) new Yaml().load(input);
        }
    }
}
