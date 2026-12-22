package gg.modl.minecraft.features.config;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.config.UnreadableConfigFile;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.MarkupTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffModeConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsConfiguredHotbarAndScoreboardValues() throws IOException {
        writeStaffModeConfig(
                "staff_hotbar:",
                "  2:",
                "    item: \"minecraft:stick\"",
                "    name: \"&aInspect\"",
                "    action: \"target_selector\"",
                "    lore:",
                "      - \"&7Line one\"",
                "target_hotbar:",
                "  5:",
                "    item: \"minecraft:book\"",
                "    name: \"&eNotes\"",
                "    action: \"inspect_target\"",
                "staff_scoreboard:",
                "  enabled: true",
                "  title: \"&bStaff\"",
                "  vanish: \" &7[V]\"",
                "  lines:",
                "    - \"&fPlayers: &a{online}\""
        );

        StaffModeConfig config = StaffModeConfig.load(tempDir, PluginLogger.fromJul(Logger.getLogger("test")));

        assertEquals("minecraft:stick", config.getStaffHotbar().get(2).getItem());
        assertEquals("&aInspect", config.getStaffHotbar().get(2).getName());
        assertEquals("target_selector", config.getStaffHotbar().get(2).getAction());
        assertEquals("&7Line one", config.getStaffHotbar().get(2).getLore().get(0));
        assertEquals("minecraft:book", config.getTargetHotbar().get(5).getItem());
        assertTrue(config.getStaffScoreboard().isEnabled());
        assertEquals(MarkupTemplate.parse("&bStaff"), config.getStaffScoreboard().getTitle());
        assertEquals(ChatText.fromMarkup(" &7[V]"), config.getStaffScoreboard().getVanish());
        assertEquals(Collections.singletonList(MarkupTemplate.parse("&fPlayers: &a{online}")),
                config.getStaffScoreboard().getLines());
    }

    @Test
    void usesThePackagedFileWhenFileIsMissing() throws IOException {
        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());

        assertSameAsPackaged(config);
    }

    @Test
    void usesThePackagedFileWhenFileIsMalformed() throws IOException {
        writeStaffModeConfig(
                "staff_hotbar:",
                "  0:",
                "    item: ["
        );

        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());

        assertSameAsPackaged(config);
    }

    @Test
    void packagedDefaultsMatchTheBundledLayout() throws IOException {
        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());

        assertEquals("random_teleport", config.getStaffHotbar().get(4).getAction());
        assertEquals("vanish_toggle", config.getStaffHotbar().get(7).getAction());
        assertEquals("minecraft:gray_dye", config.getStaffHotbar().get(7).getToggleItem());
        assertEquals("staff_menu", config.getStaffHotbar().get(8).getAction());
        assertEquals("teleport_to_target", config.getTargetHotbar().get(0).getAction());
        assertEquals("hackreport_target", config.getTargetHotbar().get(6).getAction());
        assertEquals("stop_target", config.getTargetHotbar().get(8).getAction());
        assertTrue(config.getStaffScoreboard().isEnabled());
        assertTrue(config.getTargetScoreboard().isEnabled());
    }

    @Test
    void anEmptyHotbarSectionUsesThePackagedSectionAndKeepsTheOtherOne() throws IOException {
        writeStaffModeConfig(
                "staff_hotbar: {}",
                "target_hotbar:",
                "  2:",
                "    item: \"minecraft:book\"",
                "    name: \"&eNotes\"",
                "    action: \"inspect_target\""
        );

        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());

        assertEquals(packaged().getStaffHotbar(), config.getStaffHotbar());
        assertEquals("random_teleport", config.getStaffHotbar().get(4).getAction());
        assertEquals("staff_menu", config.getStaffHotbar().get(8).getAction());
        assertEquals(1, config.getTargetHotbar().size());
        assertEquals("inspect_target", config.getTargetHotbar().get(2).getAction());
    }

    @Test
    void aSectionOfTheWrongShapeDoesNotMixDefaultsIntoACustomHotbar() throws IOException {
        writeStaffModeConfig(
                "staff_hotbar:",
                "  2:",
                "    item: \"minecraft:stick\"",
                "    action: \"target_selector\"",
                "target_hotbar:",
                "  - \"minecraft:book\""
        );

        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());

        assertSameAsPackaged(config);
        assertNull(config.getStaffHotbar().get(2));
    }

    @Test
    void reloadOfAMalformedFileThrowsAndKeepsThePreviousConfiguration() throws IOException {
        writeStaffModeConfig(
                "staff_hotbar:",
                "  2:",
                "    item: \"minecraft:stick\"",
                "    action: \"target_selector\""
        );
        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());
        writeStaffModeConfig(
                "staff_hotbar:",
                "  2:",
                "    item: \"minecraft:stick\"",
                "target_hotbar:",
                "  - \"minecraft:book\""
        );

        assertThrows(UnreadableConfigFile.class, () -> config.use(StaffModeConfig.readSnapshot(tempDir)));

        assertEquals(1, config.getStaffHotbar().size());
        assertEquals("minecraft:stick", config.getStaffHotbar().get(2).getItem());
        assertEquals(packaged().getTargetHotbar(), config.getTargetHotbar());
    }

    @Test
    void reloadOfBrokenYamlThrowsAndKeepsThePreviousConfiguration() throws IOException {
        writeStaffModeConfig(
                "staff_hotbar:",
                "  2:",
                "    item: \"minecraft:stick\""
        );
        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());
        writeStaffModeConfig(
                "staff_hotbar:",
                "  0:",
                "    item: ["
        );

        assertThrows(UnreadableConfigFile.class, () -> config.use(StaffModeConfig.readSnapshot(tempDir)));

        assertEquals("minecraft:stick", config.getStaffHotbar().get(2).getItem());
    }

    @Test
    void reloadAppliesAValidFile() throws IOException {
        StaffModeConfig config = StaffModeConfig.load(tempDir, logger());
        writeStaffModeConfig(
                "staff_hotbar:",
                "  2:",
                "    item: \"minecraft:stick\"",
                "staff_scoreboard:",
                "  enabled: false"
        );

        config.use(StaffModeConfig.readSnapshot(tempDir));

        assertEquals(1, config.getStaffHotbar().size());
        assertEquals("minecraft:stick", config.getStaffHotbar().get(2).getItem());
        assertFalse(config.getStaffScoreboard().isEnabled());
        assertEquals(packaged().getTargetScoreboard(), config.getTargetScoreboard());
    }

    private StaffModeConfig packaged() throws IOException {
        Path packagedDir = Files.createDirectories(tempDir.resolve("packaged"));
        String packagedText = ServerFeaturesManagedConfigs.STAFF_MODE.readPackagedDefault();
        assertNotNull(packagedText);
        Files.write(packagedDir.resolve("staff_mode.yml"), packagedText.getBytes(StandardCharsets.UTF_8));
        return StaffModeConfig.load(packagedDir, logger());
    }

    private void assertSameAsPackaged(StaffModeConfig config) throws IOException {
        StaffModeConfig packaged = packaged();
        assertEquals(packaged.getStaffHotbar(), config.getStaffHotbar());
        assertEquals(packaged.getTargetHotbar(), config.getTargetHotbar());
        assertEquals(packaged.getStaffScoreboard(), config.getStaffScoreboard());
        assertEquals(packaged.getTargetScoreboard(), config.getTargetScoreboard());
        assertFalse(packaged.getStaffHotbar().isEmpty());
        assertFalse(packaged.getTargetHotbar().isEmpty());
    }

    private static PluginLogger logger() {
        return PluginLogger.fromJul(Logger.getLogger("test"));
    }

    private void writeStaffModeConfig(String... lines) throws IOException {
        Files.write(tempDir.resolve("staff_mode.yml"),
                String.join(System.lineSeparator(), lines).getBytes(StandardCharsets.UTF_8));
    }
}
