package gg.modl.minecraft.core.config.yaml;

import gg.modl.minecraft.core.config.ConfigManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyGuiSectionMigrationTest {
    private static final String CRLF = "\r\n";

    @TempDir
    Path dataFolder;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void aLegacySectionMovesOutKeepingABackupAndTheLineEndings() throws IOException {
        String original = "locale: en_US" + CRLF + "report_gui:" + CRLF + "  enabled: true" + CRLF
                + "  title: Report" + CRLF + "debug: false" + CRLF;
        Path config = dataFolder.resolve("config.yml");
        Files.write(config, original.getBytes(StandardCharsets.UTF_8));

        new ConfigManager(dataFolder, logger);

        assertEquals(original, read(dataFolder.resolve("config.yml.bak")));
        String migrated = read(config);
        assertTrue(migrated.startsWith("locale: en_US" + CRLF + "debug: false" + CRLF));
        assertFalse(migrated.contains("report_gui"));
        String extracted = read(dataFolder.resolve("report_gui.yml"));
        assertTrue(extracted.contains("title: Report" + CRLF));
        assertFalse(extracted.replace(CRLF, "").contains("\n"));
    }

    @Test
    void aCommentInColumnZeroBetweenSlotsKeepsEverySlotTogether() throws IOException {
        Path config = write("locale: de_DE",
                "",
                "# The punish menu",
                "punish_gui:",
                "  1:",
                "    enabled: true",
                "    ordinal: 6",
                "# slot 3",
                "  3:",
                "    enabled: true",
                "    ordinal: 7",
                "",
                "# Output",
                "debug: true");

        ConfigManager manager = new ConfigManager(dataFolder, logger);

        assertEquals("locale: de_DE\n\n# Output\ndebug: true\n", read(config));
        assertEquals("# The punish menu\n1:\n  enabled: true\n  ordinal: 6\n# slot 3\n3:\n  enabled: true\n  ordinal: 7\n",
                read(dataFolder.resolve("punish_gui.yml")));
        assertEquals(new HashSet<>(Arrays.asList(1, 3)), manager.getPunishGuiConfig().getSlots().keySet());
        assertEquals("de_DE", manager.getRuntimeConfigSource().root().get("locale"));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void everyLegacySectionMovesAtOnceAndTheMenuFileThatExistsWins() throws IOException {
        Path config = write("punish_gui:", "  1: {enabled: true, ordinal: 6}", "report_gui:", "  2: {enabled: true, title: Old}",
                "staff_members_menu:", "  rows: 3", "debug: true");
        TempConfigs.write(dataFolder.resolve("report_gui.yml"), "2: {enabled: true, title: New}");

        ConfigManager manager = new ConfigManager(dataFolder, logger);

        assertEquals("debug: true\n", read(config));
        assertEquals(Collections.singleton(1), manager.getPunishGuiConfig().getSlots().keySet());
        assertEquals("New", manager.getReportGuiConfig().getSlot(2).getTitle());
    }

    @Test
    void aSectionThatCannotBeMovedSafelyStaysInConfigYmlAndInUse() throws IOException {
        Path config = write("punish_gui: {1: {enabled: true, ordinal: 6}}", "debug: true");
        String original = read(config);

        ConfigManager manager = new ConfigManager(dataFolder, logger);

        assertEquals(original, read(config));
        assertFalse(Files.exists(dataFolder.resolve("config.yml.bak")));
        assertFalse(Files.exists(dataFolder.resolve("punish_gui.yml")));
        assertTrue(Files.exists(dataFolder.resolve("report_gui.yml")));
        assertEquals(Collections.singleton(1), manager.getPunishGuiConfig().getSlots().keySet());
        assertEquals(Collections.singletonList(
                "Could not move punish_gui out of config.yml safely; leaving config.yml as it is."), logger.warnings());
    }

    @Test
    void aConfigYmlThatWouldLoseAnotherValueIsLeftAlone() throws IOException {
        Path config = write("punish_gui:", "  1: &slot {enabled: true, ordinal: 6}", "copy: *slot");
        String original = read(config);

        new ConfigManager(dataFolder, logger);

        assertEquals(original, read(config));
        assertFalse(Files.exists(dataFolder.resolve("punish_gui.yml")));
        assertEquals(Collections.singletonList(
                "Could not move punish_gui out of config.yml safely; leaving config.yml as it is."), logger.warnings());
    }

    @Test
    void aConfigWithoutLegacySectionsIsNotRewritten() throws IOException {
        Path config = dataFolder.resolve("config.yml");
        Files.write(config, "locale: en_US\n\n\n".getBytes(StandardCharsets.UTF_8));

        new ConfigManager(dataFolder, logger);

        assertFalse(Files.exists(dataFolder.resolve("config.yml.bak")));
        assertTrue(read(config).startsWith("locale: en_US\n\n\n"));
    }

    private Path write(String... lines) throws IOException {
        Path config = dataFolder.resolve("config.yml");
        Files.write(config, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        return config;
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
