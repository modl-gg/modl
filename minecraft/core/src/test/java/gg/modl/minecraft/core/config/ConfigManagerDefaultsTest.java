package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.YamlValues;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigManagerDefaultsTest {
    @TempDir
    Path dataFolder;

    @ParameterizedTest
    @ValueSource(strings = {"", "realtime: [unclosed", "realtime:\nstaff_chat:\npunishment_type_items_by_ordinal:"})
    void everyMissingValueFallsBackToTheBundledConfig(String configYml) throws IOException {
        TempConfigs.write(dataFolder.resolve("config.yml"), configYml);

        ConfigManager manager = new ConfigManager(dataFolder, new RecordingPluginLogger());

        assertTrue(manager.getRealtimeConfig().isEnabled());
        assertEquals(packagedBoolean("realtime.enabled"), manager.getRealtimeConfig().isEnabled());
        assertEquals(packagedBoolean("staff_2fa.enabled"), manager.getStaff2faConfig().isEnabled());
        assertEquals(packagedBoolean("panel_login.allow_offline_mode"), manager.getPanelLoginConfig().isAllowOfflineMode());
        assertEquals(packagedBoolean("staff_mode.vanish_on_enable"), manager.getStaffModeSettings().isVanishOnEnable());
        assertEquals(packagedBoolean("staff_mode.hide_vanished_deaths"), manager.getStaffModeSettings().isHideVanishedDeaths());
        assertEquals(((Number) packaged("chat_management.clear_lines")).intValue(),
                manager.getChatManagementConfig().getClearLines());
        assertEquals(packaged("standing_gui.social_status.item"), manager.getStandingGuiConfig().getSocialItem());
        assertEquals(packaged("standing_gui.gameplay_status.item"), manager.getStandingGuiConfig().getGameplayItem());

        Map<Integer, String> items = manager.getPunishmentTypeItems();
        assertEquals("minecraft:orange_wool", items.get(1));
        assertEquals("minecraft:red_wool", items.get(2));
        assertEquals(PackagedConfig.section("punishment_type_items_by_ordinal").size(), items.size());

        ConfigManager.StaffChatConfig staffChat = manager.getStaffChatConfig();
        assertEquals(packagedBoolean("staff_chat.enabled"), staffChat.isEnabled());
        assertTrue(staffChat.isPrefixed(packaged("staff_chat.prefix") + "hello"));
        assertEquals("§b[Staff] §fSteve: §7hello", staffChat.formatMessage(ChatText.value("Steve"), null, "hello").legacyText());
        assertEquals(ConfigManager.StaffChatConfig.packagedDefaults(), staffChat);
    }

    private static boolean packagedBoolean(String path) {
        return (Boolean) packaged(path);
    }

    private static Object packaged(String path) {
        return YamlValues.nested(PackagedConfig.root(), path);
    }
}
