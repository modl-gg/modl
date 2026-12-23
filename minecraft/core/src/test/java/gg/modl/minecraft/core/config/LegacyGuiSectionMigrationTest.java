package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyGuiSectionMigrationTest {
    private static final String CRLF = "\r\n";

    @TempDir
    Path dataFolder;

    @Test
    void aLegacySectionMovesOutKeepingABackupAndTheLineEndings() throws IOException {
        String original = "locale: en_US" + CRLF + "report_gui:" + CRLF + "  enabled: true" + CRLF
                + "  title: Report" + CRLF + "debug: false" + CRLF;
        Path config = dataFolder.resolve("config.yml");
        Files.write(config, original.getBytes(StandardCharsets.UTF_8));

        new ConfigManager(dataFolder, new RecordingPluginLogger());

        assertEquals(original, read(dataFolder.resolve("config.yml.bak")));
        String migrated = read(config);
        assertTrue(migrated.startsWith("locale: en_US" + CRLF + "debug: false" + CRLF));
        assertFalse(migrated.contains("report_gui"));
        String extracted = read(dataFolder.resolve("report_gui.yml"));
        assertTrue(extracted.contains("title: Report" + CRLF));
        assertFalse(extracted.replace(CRLF, "").contains("\n"));
    }

    @Test
    void aConfigWithoutLegacySectionsIsNotRewritten() throws IOException {
        Path config = dataFolder.resolve("config.yml");
        Files.write(config, "locale: en_US\n\n\n".getBytes(StandardCharsets.UTF_8));

        new ConfigManager(dataFolder, new RecordingPluginLogger());

        assertFalse(Files.exists(dataFolder.resolve("config.yml.bak")));
        assertTrue(read(config).startsWith("locale: en_US\n\n\n"));
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
