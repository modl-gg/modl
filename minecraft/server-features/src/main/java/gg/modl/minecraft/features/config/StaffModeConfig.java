package gg.modl.minecraft.features.config;

import gg.modl.minecraft.features.resource.FeaturesYamlResource;
import gg.modl.minecraft.core.config.UnreadableConfigFile;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.MarkupTemplate;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class StaffModeConfig {

    private static final String STAFF_HOTBAR = "staff_hotbar";
    private static final String TARGET_HOTBAR = "target_hotbar";
    private static final String STAFF_SCOREBOARD = "staff_scoreboard";
    private static final String TARGET_SCOREBOARD = "target_scoreboard";
    private static final String DEFAULT_ITEM = "minecraft:stone";
    private static final int FIRST_SLOT = 0;
    private static final int LAST_SLOT = 8;

    private volatile Snapshot current;

    private StaffModeConfig(Snapshot current) {
        this.current = current;
    }

    public static StaffModeConfig load(Path dataFolder, PluginLogger logger) {
        try {
            return new StaffModeConfig(readSnapshot(dataFolder));
        } catch (UnreadableConfigFile unreadable) {
            logger.warning("[StaffMode] Failed to load " + fileName() + ": " + unreadable.getProblem());
        } catch (RuntimeException e) {
            logger.warning("[StaffMode] Failed to load " + fileName() + ": " + e.getMessage());
        }
        return new StaffModeConfig(PackagedDefaults.SNAPSHOT);
    }

    public void use(Snapshot next) {
        current = next;
    }

    public Map<Integer, HotbarItem> getStaffHotbar() {
        return current.staffHotbar;
    }

    public Map<Integer, HotbarItem> getTargetHotbar() {
        return current.targetHotbar;
    }

    public ScoreboardConfig getStaffScoreboard() {
        return current.staffScoreboard;
    }

    public ScoreboardConfig getTargetScoreboard() {
        return current.targetScoreboard;
    }

    private static String fileName() {
        return ServerFeaturesManagedConfigs.STAFF_MODE.getFileName();
    }

    private static UnreadableConfigFile invalidValue(String problem) {
        return UnreadableConfigFile.invalidValue(fileName(), problem);
    }

    public static Snapshot readSnapshot(Path dataFolder) {
        Path file = dataFolder.resolve(fileName());
        if (!Files.exists(file)) return PackagedDefaults.SNAPSHOT;
        return withDefaults(FeaturesYamlResource.loadMap(file), PackagedDefaults.SNAPSHOT);
    }

    private static Snapshot withDefaults(Map<?, ?> data, Snapshot defaults) {
        return new Snapshot(
                hotbarOr(data, STAFF_HOTBAR, defaults.staffHotbar),
                hotbarOr(data, TARGET_HOTBAR, defaults.targetHotbar),
                scoreboardOr(data, STAFF_SCOREBOARD, defaults.staffScoreboard),
                scoreboardOr(data, TARGET_SCOREBOARD, defaults.targetScoreboard));
    }

    private static Map<Integer, HotbarItem> hotbarOr(Map<?, ?> data, String key, Map<Integer, HotbarItem> fallback) {
        Map<?, ?> section = optionalSection(data, key);
        if (section == null) return fallback;
        Map<Integer, HotbarItem> hotbar = parseHotbar(key, section);
        return hotbar.isEmpty() ? fallback : hotbar;
    }

    private static ScoreboardConfig scoreboardOr(Map<?, ?> data, String key, ScoreboardConfig fallback) {
        Map<?, ?> section = optionalSection(data, key);
        return section == null ? fallback : parseScoreboard(key, section);
    }

    private static @Nullable Map<?, ?> optionalSection(Map<?, ?> data, String key) {
        Object value = data.get(key);
        if (value == null) return null;
        if (value instanceof Map<?, ?>) return (Map<?, ?>) value;
        throw invalidValue(key + " must be a section");
    }

    private static Map<?, ?> requiredSection(Map<?, ?> data, String key) {
        Map<?, ?> section = optionalSection(data, key);
        if (section == null) throw new IllegalStateException("The plugin jar's " + fileName() + " has no " + key);
        return section;
    }

    private static Map<Integer, HotbarItem> parseHotbar(String key, Map<?, ?> raw) {
        Map<Integer, HotbarItem> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            String path = key + "." + entry.getKey();
            result.put(slot(path, entry.getKey()), parseHotbarItem(path, entry.getValue()));
        }
        return Collections.unmodifiableMap(result);
    }

    private static int slot(String path, @Nullable Object key) {
        Integer slot = YamlValues.coerceInt(key);
        if (slot == null || slot < FIRST_SLOT || slot > LAST_SLOT) {
            throw invalidValue(path + " is not a hotbar slot from " + FIRST_SLOT + " to " + LAST_SLOT);
        }
        return slot;
    }

    private static @Nullable HotbarAction action(Map<?, ?> item, String path) {
        String name = text(item, path, "action", "").trim();
        if (name.isEmpty()) return null;
        return HotbarAction.parse(name)
                .orElseThrow(() -> invalidValue(path + ".action is not a staff mode action: " + name));
    }

    private static boolean enabled(Map<?, ?> section, String path) {
        Object value = section.get("enabled");
        if (value == null) return false;
        Boolean enabled = YamlValues.coerceBoolean(value);
        if (enabled == null) throw invalidValue(path + ".enabled must be true or false");
        return enabled;
    }

    private static HotbarItem parseHotbarItem(String path, @Nullable Object value) {
        if (!(value instanceof Map<?, ?>)) throw invalidValue(path + " must be a section");
        Map<?, ?> item = (Map<?, ?>) value;
        return new HotbarItem(
                text(item, path, "item", DEFAULT_ITEM),
                text(item, path, "name", ""),
                action(item, path),
                optionalText(item, path, "toggle_item"),
                optionalText(item, path, "toggle_name"),
                lines(item, path, "lore"),
                lines(item, path, "toggle_lore"));
    }

    private static ScoreboardConfig parseScoreboard(String key, Map<?, ?> raw) {
        List<MarkupTemplate> lines = new ArrayList<>();
        for (String line : lines(raw, key, "lines")) lines.add(MarkupTemplate.parse(line));
        return new ScoreboardConfig(
                enabled(raw, key),
                MarkupTemplate.parse(text(raw, key, "title", "")),
                ChatText.fromMarkup(text(raw, key, "vanish", "")),
                Collections.unmodifiableList(lines));
    }

    private static String text(Map<?, ?> section, String path, String key, String fallback) {
        String value = optionalText(section, path, key);
        return value == null ? fallback : value;
    }

    private static @Nullable String optionalText(Map<?, ?> section, String path, String key) {
        Object value = section.get(key);
        if (value == null) return null;
        if (value instanceof Map<?, ?> || value instanceof List<?>) {
            throw invalidValue(path + "." + key + " must be a single value");
        }
        return String.valueOf(value);
    }

    private static List<String> lines(Map<?, ?> section, String path, String key) {
        Object value = section.get(key);
        if (value == null) return Collections.emptyList();
        if (!(value instanceof List<?>)) throw invalidValue(path + "." + key + " must be a list");
        List<String> lines = new ArrayList<>();
        for (Object line : (List<?>) value) {
            lines.add(line == null ? "" : String.valueOf(line));
        }
        return Collections.unmodifiableList(lines);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Snapshot {
        private final Map<Integer, HotbarItem> staffHotbar;
        private final Map<Integer, HotbarItem> targetHotbar;
        private final ScoreboardConfig staffScoreboard;
        private final ScoreboardConfig targetScoreboard;
    }

    private static final class PackagedDefaults {
        private static final Snapshot SNAPSHOT = load();

        private static Snapshot load() {
            String text = ServerFeaturesManagedConfigs.STAFF_MODE.readPackagedDefault();
            if (text == null) throw new IllegalStateException("The plugin jar does not contain its " + fileName());
            Object parsed = new Yaml().load(text);
            if (!(parsed instanceof Map<?, ?>)) throw new IllegalStateException("The plugin jar's " + fileName() + " is empty");
            Map<?, ?> root = (Map<?, ?>) parsed;
            return new Snapshot(
                    parseHotbar(STAFF_HOTBAR, requiredSection(root, STAFF_HOTBAR)),
                    parseHotbar(TARGET_HOTBAR, requiredSection(root, TARGET_HOTBAR)),
                    parseScoreboard(STAFF_SCOREBOARD, requiredSection(root, STAFF_SCOREBOARD)),
                    parseScoreboard(TARGET_SCOREBOARD, requiredSection(root, TARGET_SCOREBOARD)));
        }
    }

    @Value
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class HotbarItem {
        String item;
        String name;
        @Nullable HotbarAction action;
        @Nullable String toggleItem;
        @Nullable String toggleName;
        List<String> lore;
        List<String> toggleLore;
    }

    @Value
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class ScoreboardConfig {
        boolean enabled;
        MarkupTemplate title;
        ChatText vanish;
        List<MarkupTemplate> lines;
    }
}
