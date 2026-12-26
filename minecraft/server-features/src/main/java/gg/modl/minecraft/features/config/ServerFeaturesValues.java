package gg.modl.minecraft.features.config;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

final class ServerFeaturesValues {
    static final String SERVER_NAME = "server-name";
    private static final String STAT_WIPE_COMMANDS = "stat-wipe-commands";
    private static final String DEBUG = "debug";
    private static final String REPORT_COOLDOWN = "report-cooldown";
    private static final String VIOLATION_THRESHOLDS = "report-violation-threshold";

    private final Map<?, ?> file;
    private final Consumer<String> problems;

    private ServerFeaturesValues(Map<?, ?> file, Consumer<String> problems) {
        this.file = file;
        this.problems = problems;
    }

    static ServerFeaturesValues of(Map<?, ?> file, PluginLogger logger) {
        return new ServerFeaturesValues(file, logger::warning);
    }

    static ServerFeaturesValues packaged() {
        return new ServerFeaturesValues(PackagedFile.ROOT, problem -> {
            throw new IllegalStateException("The plugin jar's own file is wrong: " + problem);
        });
    }

    ServerFeaturesConfig read() {
        return new ServerFeaturesConfig(debug(), statWipeCommands(), serverName(), reportCooldown(), violationThresholds());
    }

    private boolean debug() {
        Boolean configured = YamlValues.coerceBoolean(file.get(DEBUG));
        if (configured != null) return configured;
        boolean shipped = shipped(DEBUG, YamlValues.coerceBoolean(PackagedFile.ROOT.get(DEBUG)));
        reportUnusable(DEBUG, "true or false", shipped);
        return shipped;
    }

    private int reportCooldown() {
        Integer configured = YamlValues.coerceInt(file.get(REPORT_COOLDOWN));
        if (configured != null) return configured;
        int shipped = shipped(REPORT_COOLDOWN, YamlValues.coerceInt(PackagedFile.ROOT.get(REPORT_COOLDOWN)));
        reportUnusable(REPORT_COOLDOWN, "a number", shipped);
        return shipped;
    }

    private String serverName() {
        String configured = singleValue(file.get(SERVER_NAME));
        if (configured != null) return configured;
        String shipped = shipped(SERVER_NAME, singleValue(PackagedFile.ROOT.get(SERVER_NAME)));
        reportUnusable(SERVER_NAME, "a name", shipped.isEmpty() ? "an empty name" : shipped);
        return shipped;
    }

    private List<String> statWipeCommands() {
        Object configured = file.get(STAT_WIPE_COMMANDS);
        if (configured instanceof List<?>) return commands((List<?>) configured);
        String single = singleValue(configured);
        if (single != null && !single.isEmpty()) return Collections.singletonList(single);
        List<String> shipped = shippedCommands();
        if (single == null) reportUnusable(STAT_WIPE_COMMANDS, "a list of commands", String.join(", ", shipped));
        return shipped;
    }

    private List<String> commands(List<?> configured) {
        if (configured.isEmpty()) return Collections.emptyList();
        List<String> commands = new ArrayList<>();
        for (Object entry : configured) {
            String command = singleValue(entry);
            if (command == null && entry != null) {
                List<String> shipped = shippedCommands();
                reportUnusable(STAT_WIPE_COMMANDS, "a list of commands", String.join(", ", shipped));
                return shipped;
            }
            if (command == null || command.isEmpty()) {
                problems.accept(STAT_WIPE_COMMANDS + " in " + fileName() + " has a blank entry; it is ignored.");
            } else {
                commands.add(command);
            }
        }
        return commands.isEmpty() ? shippedCommands() : Collections.unmodifiableList(commands);
    }

    private static List<String> shippedCommands() {
        List<String> shipped = YamlValues.coerceStringList(PackagedFile.ROOT.get(STAT_WIPE_COMMANDS));
        if (shipped.isEmpty()) throw new IllegalStateException("The plugin jar's " + fileName() + " has no " + STAT_WIPE_COMMANDS);
        return Collections.unmodifiableList(shipped);
    }

    private Map<String, Integer> violationThresholds() {
        Object section = file.get(VIOLATION_THRESHOLDS);
        Map<String, @Nullable Object> configured = byCheck(section);
        int shared = sharedThreshold(configured.get(ServerFeaturesConfig.DEFAULT_THRESHOLD_KEY));
        if (!(section instanceof Map<?, ?>)) reportUnusable(VIOLATION_THRESHOLDS, "a section", shared);
        Map<String, Integer> thresholds = new LinkedHashMap<>();
        thresholds.put(ServerFeaturesConfig.DEFAULT_THRESHOLD_KEY, shared);
        for (Map.Entry<String, @Nullable Object> entry : configured.entrySet()) {
            String check = entry.getKey();
            if (check.equals(ServerFeaturesConfig.DEFAULT_THRESHOLD_KEY)) continue;
            Integer threshold = YamlValues.coerceInt(entry.getValue());
            if (threshold != null) thresholds.put(check, threshold);
            else reportUnusable(VIOLATION_THRESHOLDS + "." + check, "a number", shared, entry.getValue());
        }
        return Collections.unmodifiableMap(thresholds);
    }

    private static Map<String, @Nullable Object> byCheck(@Nullable Object section) {
        Map<String, @Nullable Object> byCheck = new LinkedHashMap<>();
        if (!(section instanceof Map<?, ?>)) return byCheck;
        ((Map<?, ?>) section).forEach((check, value) -> byCheck.put(String.valueOf(check).toLowerCase(Locale.ROOT), value));
        return byCheck;
    }

    private int sharedThreshold(@Nullable Object configured) {
        Integer threshold = YamlValues.coerceInt(configured);
        if (threshold != null) return threshold;
        String key = VIOLATION_THRESHOLDS + "." + ServerFeaturesConfig.DEFAULT_THRESHOLD_KEY;
        int shipped = shipped(key, YamlValues.coerceInt(YamlValues.nested(PackagedFile.ROOT, key)));
        reportUnusable(key, "a number", shipped, configured);
        return shipped;
    }

    private void reportUnusable(String key, String expected, Object used) {
        reportUnusable(key, expected, used, file.get(key));
    }

    private void reportUnusable(String key, String expected, Object used, @Nullable Object configured) {
        if (configured == null) return;
        problems.accept(key + " in " + fileName() + " must be " + expected + "; using " + used + ".");
    }

    private static @Nullable String singleValue(@Nullable Object value) {
        boolean single = value instanceof String || value instanceof Number || value instanceof Boolean;
        return single ? String.valueOf(value).trim() : null;
    }

    private static <T> T shipped(String key, @Nullable T value) {
        if (value == null) throw new IllegalStateException("The plugin jar's " + fileName() + " has no usable " + key);
        return value;
    }

    private static String fileName() {
        return ServerFeaturesManagedConfigs.SERVER_FEATURES.getFileName();
    }

    private static final class PackagedFile {
        private static final Map<?, ?> ROOT = load();

        private static Map<?, ?> load() {
            String text = ServerFeaturesManagedConfigs.SERVER_FEATURES.readPackagedDefault();
            if (text == null) throw new IllegalStateException("The plugin jar does not contain its " + fileName());
            Object parsed = new Yaml().load(text);
            if (!(parsed instanceof Map<?, ?>)) throw new IllegalStateException("The plugin jar's " + fileName() + " is empty");
            return (Map<?, ?>) parsed;
        }
    }
}
