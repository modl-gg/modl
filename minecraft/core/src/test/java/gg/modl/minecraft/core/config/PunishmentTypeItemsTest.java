package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentTypeItemsTest {
    @TempDir
    Path dataFolder;

    @Test
    void anEmptyEntryKeepsItsDefaultAndLaterEntriesStillLoad() throws IOException {
        TempConfigs.write(dataFolder.resolve("config.yml"),
                "punishment_type_items_by_ordinal:",
                "  1: minecraft:stone",
                "  2:",
                "  3: minecraft:dirt");
        RecordingPluginLogger logger = new RecordingPluginLogger();

        Map<Integer, String> items = new ConfigManager(dataFolder, logger).getPunishmentTypeItems();

        assertEquals("minecraft:stone", items.get(1));
        assertEquals("minecraft:red_wool", items.get(2));
        assertEquals("minecraft:dirt", items.get(3));
        assertEquals(1, logger.warnings().size(), String.valueOf(logger.warnings()));
        assertTrue(logger.warnings().get(0).contains("ordinal 2"));
    }

    @Test
    void anEntryWithoutAWholeNumberOrdinalIsSkippedWithAWarning() throws IOException {
        TempConfigs.write(dataFolder.resolve("config.yml"),
                "punishment_type_items_by_ordinal:",
                "  ~: minecraft:stone",
                "  first: minecraft:gravel",
                "  4: minecraft:dirt");
        RecordingPluginLogger logger = new RecordingPluginLogger();

        Map<Integer, String> items = new ConfigManager(dataFolder, logger).getPunishmentTypeItems();

        assertEquals("minecraft:dirt", items.get(4));
        assertEquals(PackagedConfig.section("punishment_type_items_by_ordinal").size(), items.size());
        assertEquals(2, logger.warnings().size(), String.valueOf(logger.warnings()));
    }
}
