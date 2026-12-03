package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiConfigReloadTest {
    @TempDir
    Path dataFolder;

    @Test
    void aReloadPicksUpAnEditedReportGuiFile() throws IOException {
        writeReportGui("Cheating");
        ConfigManager guiConfigs = new ConfigManager(dataFolder, new RecordingPluginLogger());
        assertEquals("Cheating", guiConfigs.getReportGuiConfig().getSlot(1).getTitle());

        writeReportGui("Hacking");
        guiConfigs.reloadAll();

        assertEquals("Hacking", guiConfigs.getReportGuiConfig().getSlot(1).getTitle());
    }

    @Test
    void descriptionLinesThatAreNotTextLoadAsText() throws IOException {
        TempConfigs.write(dataFolder.resolve("punish_gui.yml"),
                "1:",
                "  enabled: true",
                "  description: [30, true, null, \"&7text\"]");
        TempConfigs.write(dataFolder.resolve("report_gui.yml"),
                "info:",
                "  description: [30, true, null, \"&7text\"]",
                "1:",
                "  enabled: true",
                "  description: [30, true, null, \"&7text\"]");

        ConfigManager guiConfigs = new ConfigManager(dataFolder, new RecordingPluginLogger());

        List<String> expected = Arrays.asList("30", "true", "", "&7text");
        assertEquals(expected, guiConfigs.getPunishGuiConfig().getSlot(1).getDescription());
        assertEquals(expected, guiConfigs.getReportGuiConfig().getSlot(1).getDescription());
        assertEquals(expected, guiConfigs.getReportGuiConfig().getInfoConfig().getDescription());
    }

    private void writeReportGui(String title) throws IOException {
        TempConfigs.write(dataFolder.resolve("report_gui.yml"),
                "report_gui:",
                "  1:",
                "    enabled: true",
                "    title: \"" + title + "\"",
                "    item: \"minecraft:iron_sword\"");
    }
}
