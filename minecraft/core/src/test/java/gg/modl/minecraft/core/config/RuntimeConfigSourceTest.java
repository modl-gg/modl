package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeConfigSourceTest {

    @TempDir
    Path tempDir;

    private final PluginLogger logger = new RecordingPluginLogger();

    @Test
    void loadsRootValuesAndReturnsDefensiveMaps() throws IOException {
        TempConfigs.write(tempDir.resolve("config.yml"),
                "locale: de",
                "commands:",
                "  replay: replay|record",
                "locale_config:",
                "  timezone: UTC"
        );

        RuntimeConfigSource source = RuntimeConfigSource.load(tempDir, logger);

        assertEquals("de", source.root().get("locale"));
        assertEquals("replay|record", source.rootSection("commands").get("replay"));
        assertEquals("UTC", source.rootSection("locale_config").get("timezone"));
        assertTrue(source.rootSection("missing").isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> source.root().put("locale", "en_US"));
        assertThrows(UnsupportedOperationException.class, () -> source.rootSection("commands").put("replay", "replay"));
    }

    @Test
    void strayLegacySectionFilesAreIgnored() throws IOException {
        TempConfigs.write(tempDir.resolve("config.yml"),
                "staff_chat:",
                "  enabled: false",
                "  prefix: \"!\"",
                "chat_management:",
                "  clear_lines: 250"
        );
        TempConfigs.write(tempDir.resolve("staff_chat.yml"),
                "enabled: true",
                "prefix: \"#\""
        );
        TempConfigs.write(tempDir.resolve("chat_management.yml"), "clear_lines: 5");

        RuntimeConfigSource source = RuntimeConfigSource.load(tempDir, logger);
        Map<String, Object> staffChat = source.rootSection("staff_chat");

        assertEquals(false, staffChat.get("enabled"));
        assertEquals("!", staffChat.get("prefix"));
        assertEquals(250, source.rootSection("chat_management").get("clear_lines"));
    }

    @Test
    void configManagerReadsSectionsOnlyFromConfigYml() throws IOException {
        TempConfigs.write(tempDir.resolve("config.yml"), "staff_chat:", "  enabled: false");
        TempConfigs.write(tempDir.resolve("staff_chat.yml"), "enabled: true");
        TempConfigs.write(tempDir.resolve("realtime.yml"), "realtime:", "  enabled: false");

        ConfigManager manager = new ConfigManager(tempDir, new RecordingPluginLogger());

        assertFalse(manager.getStaffChatConfig().isEnabled());
        assertTrue(manager.getRealtimeConfig().isEnabled());
    }

    @Test
    void aConfigYmlThatIsNotYamlLoadsAsEmptyAndNamesTheFileAndThePlace() throws IOException {
        TempConfigs.write(tempDir.resolve("config.yml"), "locale: de", "logging:", "  chat: true", "  : [broken");
        RecordingPluginLogger recording = new RecordingPluginLogger();

        RuntimeConfigSource source = RuntimeConfigSource.load(tempDir, recording);

        assertTrue(source.root().isEmpty());
        assertEquals(1, recording.warnings().size());
        assertTrue(recording.warnings().get(0).startsWith("[config] Failed to load config.yml: not valid YAML at line 4, column "),
                recording.warnings().get(0));
        assertThrows(UnreadableConfigFile.class, () -> RuntimeConfigSource.read(tempDir));
    }

    @Test
    void aConfigYmlWithoutSettingsInItGivesThePackagedDefaults() throws IOException {
        for (String unusable : new String[]{"logging: [broken", "- locale\n- de"}) {
            TempConfigs.write(tempDir.resolve("config.yml"), unusable);

            RuntimeConfigSource source = RuntimeConfigSource.readOrEmpty(tempDir);
            ConfigManager manager = new ConfigManager(tempDir, new RecordingPluginLogger());

            assertTrue(source.root().isEmpty(), unusable);
            assertTrue(RuntimeConfigSource.load(tempDir, logger).root().isEmpty(), unusable);
            assertEquals(ConfigManager.StaffChatConfig.packagedDefaults(), manager.getStaffChatConfig(), unusable);
            assertEquals(ConfigManager.ChatManagementConfig.packagedDefaults(), manager.getChatManagementConfig(), unusable);
        }
    }

    @Test
    void aConfigYmlThatCannotBeReadIsReportedAsUnreadableRatherThanNotYaml() throws IOException {
        Files.createDirectory(tempDir.resolve("config.yml"));

        UnreadableConfigFile unreadable = assertThrows(UnreadableConfigFile.class, () -> RuntimeConfigSource.read(tempDir));

        assertEquals("config.yml", unreadable.getFileName());
        assertEquals("cannot be read", unreadable.getProblem());
    }

    @Test
    void loadReflectsCurrentConfigFileContents() throws IOException {
        TempConfigs.write(tempDir.resolve("config.yml"), "locale: en_US");
        RuntimeConfigSource first = RuntimeConfigSource.load(tempDir, logger);

        TempConfigs.write(tempDir.resolve("config.yml"), "locale: es");
        RuntimeConfigSource second = RuntimeConfigSource.load(tempDir, logger);

        assertEquals("en_US", first.root().get("locale"));
        assertEquals("es", second.root().get("locale"));
    }
}
