package gg.modl.minecraft.features.config;

import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.yaml.snakeyaml.Yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerFeaturesConfigTest {

    @TempDir
    Path tempDir;

    private final List<String> warnings = new ArrayList<>();
    private final PluginLogger logger = new PluginLogger() {
        @Override public void info(String message) { }
        @Override public void warning(String message) { warnings.add(message); }
        @Override public void severe(String message) { }
    };

    @Test
    void replayAndAnticheatSettingsLiveInThePanelNotInTheFile() throws IOException {
        Map<String, Object> defaults = loadClasspathServerFeaturesConfig();

        for (String key : defaults.keySet()) {
            assertFalse(key.startsWith("replay-") || key.startsWith("anticheat-"), key + " belongs to the panel settings");
        }
    }

    @Test
    void reloadReportsRestartRequiredSettingsWithoutApplyingThem() {
        ServerFeaturesConfig current = ServerFeaturesConfig.packaged();
        ServerFeaturesConfig reloaded = ServerFeaturesConfig.packaged().toBuilder()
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

        ServerFeaturesConfig current = ServerFeaturesConfig.load(writtenConfig("defaults", packaged), logger);
        ServerFeaturesConfig reloaded = ServerFeaturesConfig.load(writtenConfig("changed", changedFile), logger);
        Map<String, Object> defaults = settings(current);
        Map<String, Object> changed = settings(reloaded);
        assertEquals(packaged.keySet(), changed.keySet(), "every setting of server-features.yml needs a getter here");

        List<String> restartRequired = current.settingsNeedingRestart(reloaded);
        current.applyReloadableSettings(reloaded);
        Map<String, Object> applied = settings(current);

        assertEquals(Collections.emptyList(), warnings);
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

    @Test
    void aMissingFileUsesThePackagedValues() throws IOException {
        assertEquals(loadClasspathServerFeaturesConfig(), settings(ServerFeaturesConfig.load(tempDir, logger)));
        assertEquals(loadClasspathServerFeaturesConfig(), settings(ServerFeaturesConfig.packaged()));
        assertEquals(Collections.emptyList(), warnings);
    }

    @Test
    void aFileWithoutValuesUsesThePackagedValuesSilently() throws IOException {
        ServerFeaturesConfig config = loaded("stat-wipe-commands:", "server-name:", "debug:", "report-cooldown:",
                "report-violation-threshold:");

        assertEquals(loadClasspathServerFeaturesConfig(), settings(config));
        assertEquals(Collections.emptyList(), warnings);
    }

    @Test
    void valuesWrittenAsAnotherYamlTypeCount() throws IOException {
        ServerFeaturesConfig config = loaded("server-name: 1", "debug: \"on\"", "report-cooldown: \"30\"",
                "stat-wipe-commands: \"eco reset {player}\"", "report-violation-threshold:", "  Speed: \"4\"");

        assertEquals("1", config.getServerName());
        assertTrue(config.isDebug());
        assertEquals(30, config.getReportCooldown());
        assertEquals(Collections.singletonList("eco reset {player}"), config.getStatWipeCommands());
        assertEquals(4, config.getReportViolationThreshold("speed"));
        assertEquals(10, config.getReportViolationThreshold("Reach"));
        assertEquals(Collections.emptyList(), warnings);
    }

    @Test
    void valuesThatCannotBeUsedAreNamedAndThePackagedOnesApply() throws IOException {
        ServerFeaturesConfig config = loaded("server-name: [Hub]", "debug: maybe", "report-cooldown: 1 minute",
                "stat-wipe-commands: {first: wipe}", "report-violation-threshold: 5");

        assertEquals(loadClasspathServerFeaturesConfig(), settings(config));
        assertEquals(Arrays.asList(
                "debug in server-features.yml must be true or false; using false.",
                "stat-wipe-commands in server-features.yml must be a list of commands; using clearstats {player}.",
                "server-name in server-features.yml must be a name; using an empty name.",
                "report-cooldown in server-features.yml must be a number; using 60.",
                "report-violation-threshold in server-features.yml must be a section; using 10."), warnings);
    }

    @Test
    void aBadThresholdLeavesTheOthersAlone() throws IOException {
        ServerFeaturesConfig config = loaded("report-violation-threshold:", "  Default: 20", "  Speed: often", "  Reach: 3");

        assertEquals(20, config.getReportViolationThreshold("Speed"));
        assertEquals(3, config.getReportViolationThreshold("Reach"));
        assertEquals(Collections.singletonList(
                "report-violation-threshold.speed in server-features.yml must be a number; using 20."), warnings);
    }

    @Test
    void aBadDefaultThresholdFallsBackToThePackagedOne() throws IOException {
        ServerFeaturesConfig config = loaded("report-violation-threshold:", "  default: often", "  Reach: 3");

        assertEquals(10, config.getReportViolationThreshold("Speed"));
        assertEquals(3, config.getReportViolationThreshold("Reach"));
        assertEquals(Collections.singletonList(
                "report-violation-threshold.default in server-features.yml must be a number; using 10."), warnings);
    }

    @Test
    void anEmptyCommandListMeansThereIsNothingToWipe() throws IOException {
        assertEquals(Collections.emptyList(), loaded("stat-wipe-commands: []").getStatWipeCommands());
        assertEquals(Collections.emptyList(), warnings);
    }

    @Test
    void aBlankCommandIsIgnored() throws IOException {
        assertEquals(Collections.singletonList("eco reset {player}"),
                loaded("stat-wipe-commands:", "  - \" \"", "  - \"eco reset {player}\"").getStatWipeCommands());
        assertEquals(Collections.singletonList(
                "stat-wipe-commands in server-features.yml has a blank entry; it is ignored."), warnings);
    }

    @Test
    void aListOfOnlyBlankCommandsUsesThePackagedCommands() throws IOException {
        assertEquals(Collections.singletonList("clearstats {player}"),
                loaded("stat-wipe-commands:", "  -").getStatWipeCommands());
        assertEquals(Collections.singletonList(
                "stat-wipe-commands in server-features.yml has a blank entry; it is ignored."), warnings);
    }

    @Test
    void aCommandThatYamlReadsAsASectionIsNotRun() throws IOException {
        assertEquals(Collections.singletonList("clearstats {player}"),
                loaded("stat-wipe-commands:", "  - say wiped: yes").getStatWipeCommands());
        assertEquals(Collections.singletonList(
                "stat-wipe-commands in server-features.yml must be a list of commands; using clearstats {player}."), warnings);
    }

    private ServerFeaturesConfig loaded(String... lines) throws IOException {
        Files.write(tempDir.resolve("server-features.yml"), String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
        return ServerFeaturesConfig.load(tempDir, logger);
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
