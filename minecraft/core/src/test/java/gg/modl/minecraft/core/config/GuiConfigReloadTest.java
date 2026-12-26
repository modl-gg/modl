package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiConfigReloadTest {
    private static final String BROKEN_LINE = "  : [broken";
    private static final Pattern NOT_YAML = Pattern.compile("\\S+\\.yml: not valid YAML at line \\d+, column \\d+ \\(.+\\)");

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

    @Test
    void aSlotThatCannotBeUsedIsNamedAndLeavesTheOthers() throws IOException {
        RecordingPluginLogger logger = new RecordingPluginLogger();
        TempConfigs.write(dataFolder.resolve("punish_gui.yml"),
                "1: {enabled: true, ordinal: six}",
                "2: {enabled: true, ordinal: \"7\"}",
                "15: {enabled: true, ordinal: 8}");
        TempConfigs.write(dataFolder.resolve("report_gui.yml"),
                "info: text",
                "1: {enabled: true}",
                "15: {enabled: true}");

        ConfigManager guiConfigs = new ConfigManager(dataFolder, logger);

        assertEquals(Collections.singleton(2), guiConfigs.getPunishGuiConfig().getSlots().keySet());
        assertEquals(Integer.valueOf(7), guiConfigs.getPunishGuiConfig().getSlot(2).getOrdinal());
        assertEquals(Collections.singleton(1), guiConfigs.getReportGuiConfig().getSlots().keySet());
        assertEquals(Arrays.asList(
                "punish GUI slot 1: ordinal 'six' is not a number",
                "Skipping punish GUI slot 15: the menu has the slots 1 to 14",
                "Skipping report GUI slot 15: the menu has the slots 1 to 14",
                "Skipping report GUI 'info': expected a mapping but got String"), logger.warnings());
    }

    @Test
    void aBrokenPunishGuiFileFailsTheReloadAndKeepsTheMenuThatWasLoaded() throws IOException {
        RecordingPluginLogger logger = new RecordingPluginLogger();
        writePunishGui("minecraft:diamond");
        ConfigManager guiConfigs = new ConfigManager(dataFolder, logger);

        writePunishGui("minecraft:diamond", BROKEN_LINE);
        RejectedConfigFiles rejected = assertThrows(RejectedConfigFiles.class, guiConfigs::reloadAll);

        assertTrue(NOT_YAML.matcher(rejected.getMessage()).matches(), rejected.getMessage());
        assertTrue(rejected.getMessage().startsWith("punish_gui.yml: "), rejected.getMessage());
        assertEquals("minecraft:diamond", guiConfigs.getPunishGuiConfig().getSlot(1).getItem());
        assertTrue(logger.warnings().stream().anyMatch(warning -> warning.startsWith(
                "[config] Failed to reload punish_gui.yml: not valid YAML at line ")), logger.warnings().toString());

        writePunishGui("minecraft:emerald");
        guiConfigs.reloadAll();

        assertEquals("minecraft:emerald", guiConfigs.getPunishGuiConfig().getSlot(1).getItem());
    }

    @Test
    void aBrokenReportGuiFileFailsTheReloadAndKeepsTheMenuThatWasLoaded() throws IOException {
        writeReportGui("Cheating");
        ConfigManager guiConfigs = new ConfigManager(dataFolder, new RecordingPluginLogger());

        writeReportGui("Hacking", BROKEN_LINE);
        RejectedConfigFiles rejected = assertThrows(RejectedConfigFiles.class, guiConfigs::reloadAll);

        assertTrue(rejected.getMessage().startsWith("report_gui.yml: not valid YAML at line "), rejected.getMessage());
        assertEquals("Cheating", guiConfigs.getReportGuiConfig().getSlot(1).getTitle());
    }

    @Test
    void aBrokenConfigYmlFailsTheReloadAndKeepsItsSettings() throws IOException {
        TempConfigs.write(dataFolder.resolve("config.yml"), "chat_management:", "  clear_lines: 250");
        ConfigManager configs = new ConfigManager(dataFolder, new RecordingPluginLogger());

        TempConfigs.write(dataFolder.resolve("config.yml"), "chat_management:", "  clear_lines: 5", BROKEN_LINE);
        RejectedConfigFiles rejected = assertThrows(RejectedConfigFiles.class, configs::reloadAll);

        assertTrue(rejected.getMessage().startsWith("config.yml: not valid YAML at line "), rejected.getMessage());
        assertEquals(250, configs.getChatManagementConfig().getClearLines());
    }

    @Test
    void aBrokenMenuFileAtStartUsesThePackagedMenuAndNamesTheFile() throws IOException {
        RecordingPluginLogger logger = new RecordingPluginLogger();
        writePunishGui("minecraft:diamond", BROKEN_LINE);

        ConfigManager guiConfigs = new ConfigManager(dataFolder, logger);

        assertEquals(PunishGuiConfig.createDefault(), guiConfigs.getPunishGuiConfig());
        assertTrue(logger.warnings().stream().anyMatch(warning -> warning.startsWith(
                "[config] Failed to load punish_gui.yml: not valid YAML at line ")), logger.warnings().toString());
    }

    private void writePunishGui(String item, String... extraLines) throws IOException {
        List<String> lines = new ArrayList<>(Arrays.asList(
                "1:",
                "  enabled: true",
                "  item: \"" + item + "\"",
                "  ordinal: 6",
                "2:",
                "  enabled: true",
                "  ordinal: 7"));
        lines.addAll(Arrays.asList(extraLines));
        TempConfigs.write(dataFolder.resolve("punish_gui.yml"), lines.toArray(new String[0]));
    }

    private void writeReportGui(String title, String... extraLines) throws IOException {
        List<String> lines = new ArrayList<>(Arrays.asList(
                "report_gui:",
                "  1:",
                "    enabled: true",
                "    title: \"" + title + "\"",
                "    item: \"minecraft:iron_sword\""));
        lines.addAll(Arrays.asList(extraLines));
        TempConfigs.write(dataFolder.resolve("report_gui.yml"), lines.toArray(new String[0]));
    }
}
