package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import gg.modl.minecraft.core.config.yaml.ConfigUpdater;
import gg.modl.minecraft.core.config.yaml.CoreManagedConfigs;
import gg.modl.minecraft.core.config.yaml.LegacyGuiSectionMigration;
import gg.modl.minecraft.core.config.yaml.ManagedConfig;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class ConfigManager implements GuiConfigSource {
    private static final String PUNISHMENT_TYPE_ITEMS = "punishment_type_items_by_ordinal";

    private final Path dataFolder;
    private final PluginLogger logger;

    private volatile LoadedConfigs loaded;

    private static final class UnreadableFiles {
        private final List<UnreadableConfigFile> files = new ArrayList<>();

        <T> T readOr(Supplier<T> read, Supplier<T> defaults) {
            try {
                return read.get();
            } catch (UnreadableConfigFile unreadable) {
                if (!isKnown(unreadable)) files.add(unreadable);
                return defaults.get();
            }
        }

        private boolean isKnown(UnreadableConfigFile unreadable) {
            for (UnreadableConfigFile file : files) {
                if (file.getFileName().equals(unreadable.getFileName())) return true;
            }
            return false;
        }
    }

    @Value
    private static class LoadedConfigs {
        RuntimeConfigSource runtimeConfigSource;
        PunishGuiConfig punishGuiConfig;
        ReportGuiConfig reportGuiConfig;
        StandingGuiConfig standingGuiConfig;
        StaffChatConfig staffChatConfig;
        ChatManagementConfig chatManagementConfig;
        Staff2faConfig staff2faConfig;
        RealtimeConfig realtimeConfig;
        PanelLoginConfig panelLoginConfig;
        StaffModeSettings staffModeSettings;
        Map<Integer, String> punishmentTypeItems;
    }

    @Value
    public static class StaffChatConfig {
        private static final String SECTION = "staff_chat";

        boolean enabled;
        @Getter(AccessLevel.NONE) String prefix;
        @Getter(AccessLevel.NONE) String format;

        public static StaffChatConfig packagedDefaults() {
            return from(ConfiguredSection.packaged(SECTION));
        }

        static StaffChatConfig from(ConfiguredSection section) {
            return new StaffChatConfig(section.bool("enabled"), section.string("prefix"), section.string("format"));
        }

        public boolean isPrefixed(String message) {
            return !prefix.trim().isEmpty() && message.startsWith(prefix);
        }

        public String stripPrefix(String message) {
            return isPrefixed(message) ? message.substring(prefix.length()) : message;
        }

        public ChatText formatMessage(ChatText inGameName, @Nullable ChatText panelName, String message) {
            return ChatText.fromMarkup(format, mapOf(
                    "player", inGameName,
                    "panel-name", panelName != null ? panelName : inGameName,
                    "message", message));
        }
    }

    @Value
    public static class ChatManagementConfig {
        public static final int MAX_CLEAR_LINES = 500;
        private static final String SECTION = "chat_management";

        int clearLines;

        private ChatManagementConfig(int configured) {
            this.clearLines = Math.max(1, Math.min(configured, MAX_CLEAR_LINES));
        }

        public static ChatManagementConfig packagedDefaults() {
            return from(ConfiguredSection.packaged(SECTION));
        }

        static ChatManagementConfig from(ConfiguredSection section) {
            return new ChatManagementConfig(section.integer("clear_lines"));
        }

        public int linesToClear(@Nullable String requested) {
            if (requested == null || requested.trim().isEmpty()) return clearLines;
            try {
                int parsed = Integer.parseInt(requested.trim());
                return parsed >= 1 ? Math.min(parsed, MAX_CLEAR_LINES) : clearLines;
            } catch (NumberFormatException notANumber) {
                return clearLines;
            }
        }
    }

    @Value
    public static class Staff2faConfig {
        boolean enabled;
    }

    @Value
    public static class RealtimeConfig {
        boolean enabled;
    }

    @Value
    public static class PanelLoginConfig {
        boolean allowOfflineMode;
    }

    @Value
    public static class StaffModeSettings {
        boolean vanishOnEnable;
        boolean hideVanishedDeaths;

        static StaffModeSettings from(ConfiguredSection section) {
            return new StaffModeSettings(section.bool("vanish_on_enable"), section.bool("hide_vanished_deaths"));
        }
    }

    @Value
    public static class StandingGuiConfig {
        private static final String SECTION = "standing_gui";

        String socialItem;
        String gameplayItem;

        public static StandingGuiConfig packagedDefaults() {
            return from(ConfiguredSection.packaged(SECTION));
        }

        static StandingGuiConfig from(ConfiguredSection section) {
            return new StandingGuiConfig(section.string("social_status.item"), section.string("gameplay_status.item"));
        }
    }

    public ConfigManager(Path dataFolder, PluginLogger logger) {
        this.dataFolder = dataFolder;
        this.logger = logger;
        createDefaultGuiConfigFiles(new LegacyGuiSectionMigration(dataFolder, logger).filesLeftInConfigYml());
        UnreadableFiles unreadable = new UnreadableFiles();
        this.loaded = load(unreadable);
        for (UnreadableConfigFile file : unreadable.files) logger.warning(ConfigFileNotices.usingDefaults(file));
    }

    public void reloadAll() {
        UnreadableFiles unreadable = new UnreadableFiles();
        LoadedConfigs reloaded = load(unreadable);
        if (!unreadable.files.isEmpty()) {
            for (UnreadableConfigFile file : unreadable.files) logger.warning(ConfigFileNotices.keepingPrevious(file));
            throw new RejectedConfigFiles(unreadable.files);
        }
        loaded = reloaded;
    }

    public RuntimeConfigSource getRuntimeConfigSource() {
        return loaded.getRuntimeConfigSource();
    }

    @Override
    public PunishGuiConfig getPunishGuiConfig() {
        return loaded.getPunishGuiConfig();
    }

    @Override
    public ReportGuiConfig getReportGuiConfig() {
        return loaded.getReportGuiConfig();
    }

    public StandingGuiConfig getStandingGuiConfig() {
        return loaded.getStandingGuiConfig();
    }

    public StaffChatConfig getStaffChatConfig() {
        return loaded.getStaffChatConfig();
    }

    public ChatManagementConfig getChatManagementConfig() {
        return loaded.getChatManagementConfig();
    }

    public Staff2faConfig getStaff2faConfig() {
        return loaded.getStaff2faConfig();
    }

    public RealtimeConfig getRealtimeConfig() {
        return loaded.getRealtimeConfig();
    }

    public PanelLoginConfig getPanelLoginConfig() {
        return loaded.getPanelLoginConfig();
    }

    public StaffModeSettings getStaffModeSettings() {
        return loaded.getStaffModeSettings();
    }

    public Map<Integer, String> getPunishmentTypeItems() {
        return loaded.getPunishmentTypeItems();
    }

    private LoadedConfigs load(UnreadableFiles unreadable) {
        RuntimeConfigSource source = unreadable.readOr(() -> RuntimeConfigSource.read(dataFolder), RuntimeConfigSource::empty);
        return new LoadedConfigs(
                source,
                unreadable.readOr(() -> PunishGuiConfig.read(dataFolder, logger), PunishGuiConfig::createDefault),
                unreadable.readOr(() -> ReportGuiConfig.read(dataFolder, logger), ReportGuiConfig::createDefault),
                StandingGuiConfig.from(ConfiguredSection.of(source, StandingGuiConfig.SECTION)),
                StaffChatConfig.from(ConfiguredSection.of(source, StaffChatConfig.SECTION)),
                ChatManagementConfig.from(ConfiguredSection.of(source, ChatManagementConfig.SECTION)),
                new Staff2faConfig(enabled(source, "staff_2fa")),
                new RealtimeConfig(enabled(source, "realtime")),
                new PanelLoginConfig(ConfiguredSection.of(source, "panel_login").bool("allow_offline_mode")),
                StaffModeSettings.from(ConfiguredSection.of(source, "staff_mode")),
                loadPunishmentTypeItems(source));
    }

    private static boolean enabled(RuntimeConfigSource source, String sectionName) {
        return ConfiguredSection.of(source, sectionName).bool("enabled");
    }

    private Map<Integer, String> loadPunishmentTypeItems(RuntimeConfigSource source) {
        Map<Integer, String> items = new HashMap<>();
        putPunishmentTypeItems(PackagedConfig.section(PUNISHMENT_TYPE_ITEMS), items, problem -> {
            throw new IllegalStateException("The plugin jar's config.yml is invalid: " + problem);
        });
        Object configured = source.root().get(PUNISHMENT_TYPE_ITEMS);
        if (configured instanceof Map) putPunishmentTypeItems((Map<?, ?>) configured, items, logger::warning);
        return items;
    }

    private static void putPunishmentTypeItems(Map<?, ?> entries, Map<Integer, String> items, Consumer<String> problems) {
        for (Map.Entry<?, ?> entry : entries.entrySet()) {
            Integer ordinal = ordinalOf(entry.getKey());
            if (ordinal == null) {
                problems.accept("Skipping punishment type item with malformed ordinal '" + entry.getKey() + "'; it must be a whole number.");
                continue;
            }
            String itemId = materialId(YamlValues.coerceString(entry.getValue(), ""));
            if (isMalformedMaterialId(itemId)) {
                problems.accept("Skipping malformed punishment type item id '" + entry.getValue() + "' for ordinal " + ordinal + "; keeping default.");
                continue;
            }
            items.put(ordinal, itemId);
        }
    }

    private static @Nullable Integer ordinalOf(@Nullable Object key) {
        if (key instanceof Integer) return (Integer) key;
        if (!(key instanceof String)) return null;
        try {
            return Integer.parseInt(((String) key).trim());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static String materialId(String configured) {
        String[] parts = configured.split(":");
        return parts.length > 2 ? parts[0] + ":" + parts[1] : configured;
    }

    private static boolean isMalformedMaterialId(String itemId) {
        if (itemId.trim().isEmpty()) return true;
        for (String part : itemId.split(":", -1)) {
            if (part.trim().isEmpty()) return true;
        }
        return false;
    }

    private void createDefaultGuiConfigFiles(Set<String> leftInConfigYml) {
        for (ManagedConfig config : CoreManagedConfigs.guiConfigs()) {
            if (leftInConfigYml.contains(config.getFileName())) continue;
            if (ConfigUpdater.update(config, dataFolder, logger).isCreated()) {
                logger.debug("Created default config file: " + config.getFileName());
            }
        }
    }
}
