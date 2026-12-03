package gg.modl.minecraft.features.config;

import gg.modl.minecraft.features.resource.FeaturesYamlResource;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.UncheckedIOException;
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

    private volatile Snapshot current;

    private StaffModeConfig(Snapshot current) {
        this.current = current;
    }

    public static StaffModeConfig load(Path dataFolder, PluginLogger logger) {
        try {
            return new StaffModeConfig(read(dataFolder));
        } catch (IOException | RuntimeException e) {
            logger.warning("[StaffMode] Failed to load " + fileName() + ": " + e.getMessage());
            return new StaffModeConfig(PackagedDefaults.SNAPSHOT);
        }
    }

    public static Snapshot readSnapshot(Path dataFolder) {
        try {
            return read(dataFolder);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + fileName(), e);
        }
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

    private static Snapshot read(Path dataFolder) throws IOException {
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
        throw new IllegalArgumentException(key + " must be a section");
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
        if (key instanceof Number) return ((Number) key).intValue();
        try {
            return Integer.parseInt(String.valueOf(key).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(path + " is not a hotbar slot number", e);
        }
    }

    private static HotbarItem parseHotbarItem(String path, @Nullable Object value) {
        if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException(path + " must be a section");
        Map<?, ?> item = (Map<?, ?>) value;
        return new HotbarItem(
                text(item, path, "item", DEFAULT_ITEM),
                text(item, path, "name", ""),
                text(item, path, "action", ""),
                optionalText(item, path, "toggle_item"),
                optionalText(item, path, "toggle_name"),
                lines(item, path, "lore"),
                lines(item, path, "toggle_lore"));
    }

    private static ScoreboardConfig parseScoreboard(String key, Map<?, ?> raw) {
        return new ScoreboardConfig(
                Boolean.TRUE.equals(raw.get("enabled")),
                text(raw, key, "title", ""),
                text(raw, key, "vanish", ""),
                lines(raw, key, "lines"));
    }

    private static String text(Map<?, ?> section, String path, String key, String fallback) {
        String value = optionalText(section, path, key);
        return value == null ? fallback : value;
    }

    private static @Nullable String optionalText(Map<?, ?> section, String path, String key) {
        Object value = section.get(key);
        if (value == null) return null;
        if (value instanceof Map<?, ?> || value instanceof List<?>) {
            throw new IllegalArgumentException(path + "." + key + " must be a single value");
        }
        return String.valueOf(value);
    }

    private static List<String> lines(Map<?, ?> section, String path, String key) {
        Object value = section.get(key);
        if (value == null) return Collections.emptyList();
        if (!(value instanceof List<?>)) throw new IllegalArgumentException(path + "." + key + " must be a list");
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
        String action;
        @Nullable String toggleItem;
        @Nullable String toggleName;
        List<String> lore;
        List<String> toggleLore;
    }

    @Value
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class ScoreboardConfig {
        boolean enabled;
        String title;
        String vanish;
        List<String> lines;
    }
}
