package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiConfigDefaultsTest {
    private static final PluginLogger SILENT = new PluginLogger() {
        @Override public void info(String message) { }
        @Override public void warning(String message) { }
        @Override public void severe(String message) { }
    };

    @TempDir
    Path dataDirectory;

    @Test
    void theReportMenuDefaultsAreThePackagedReportGuiFile() {
        ReportGuiConfig defaults = ReportGuiConfig.createDefault();

        assertNull(defaults.getInfoConfig().getTitle());
        assertNull(defaults.getInfoConfig().getDescription());
        assertEquals(8, defaults.getSlots().values().stream().filter(ReportGuiConfig.ReportSlotConfig::isEnabled).count());
        assertTrue(defaults.getSlot(2).isChatReport());
        assertEquals("chat_abuse", defaults.getSlot(2).getCategory());
        assertTrue(defaults.getSlots().values().stream()
                .filter(ReportGuiConfig.ReportSlotConfig::isEnabled)
                .allMatch(slot -> slot.getCategory() != null && slot.getTitle() == null && slot.getDescription() == null));
        assertEquals(defaults, ReportGuiConfig.read(dataDirectory, SILENT));
    }

    @Test
    void thePunishMenuDefaultsAreThePackagedPunishGuiFile() {
        PunishGuiConfig defaults = PunishGuiConfig.createDefault();

        assertEquals(12, defaults.getSlots().size());
        assertTrue(defaults.getSlots().values().stream().allMatch(PunishGuiConfig.PunishSlotConfig::isEnabled));
        assertEquals(Integer.valueOf(6), defaults.getSlot(1).getOrdinal());
        assertEquals("minecraft:feather", defaults.getSlot(1).getItem());
        assertEquals(Arrays.asList("&7{staff-description}", "", "{social-status-line}", "", "{click-hint}"),
                defaults.getSlot(1).getDescription());
        assertEquals(Arrays.asList("&7{staff-description}", "", "{gameplay-status-line}", "", "{click-hint}"),
                defaults.getSlot(5).getDescription());
        assertEquals(Arrays.asList("&7{staff-description}", "", "{click-hint}"), defaults.getSlot(9).getDescription());
        assertTrue(defaults.getSlots().values().stream()
                .flatMap(slot -> slot.getDescription().stream())
                .noneMatch(line -> line.contains("Click")));
        assertEquals(defaults, PunishGuiConfig.read(dataDirectory, SILENT));
    }
}
