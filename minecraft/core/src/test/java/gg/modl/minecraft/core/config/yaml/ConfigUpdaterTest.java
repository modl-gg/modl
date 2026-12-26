package gg.modl.minecraft.core.config.yaml;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ConfigUpdaterTest {

    private static final PluginLogger LOGGER = new PluginLogger() {
        @Override public void info(String message) {}
        @Override public void warning(String message) {}
        @Override public void severe(String message) {}
    };

    @TempDir
    Path dataFolder;

    @Test
    void createsFileFromPackagedDefaultWhenMissing() {
        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertTrue(update.isCreated());
        assertTrue(Files.exists(dataFolder.resolve("config.yml")));
    }

    @Test
    void reportsNothingToDoForAnUntouchedDefault() {
        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        ConfigUpdate second = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertFalse(second.isChanged());
    }

    @Test
    void addsMissingTopLevelKeyWithItsComments() throws IOException {
        write("config.yml", "# Language for in-game messages\nlocale: \"en_US\"\n");

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        String result = read("config.yml");
        assertTrue(update.getAddedPaths().contains("debug"));
        assertTrue(result.contains("locale: \"en_US\""));
        assertTrue(result.contains("# Verbose console logging."));
        assertTrue(result.contains("debug: false"));
    }

    @Test
    void keepsExistingValuesAndCommentsUntouched() throws IOException {
        write("config.yml", "# my own note\nlocale: \"de_DE\"\ndebug: true\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        String result = read("config.yml");
        assertTrue(result.contains("# my own note"));
        assertTrue(result.contains("locale: \"de_DE\""));
        assertTrue(result.contains("debug: true"));
        assertFalse(result.contains("debug: false"));
    }

    @Test
    void insertsNestedKeyInsideItsParentSection() throws IOException {
        write("config.yml", "server:\n  name: \"Mine\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertEquals(false, valueAt("config.yml", "server", "query_mojang"));
        assertEquals("Mine", valueAt("config.yml", "server", "name"));
    }

    @Test
    void neverTouchesAFullyDynamicFile() throws IOException {
        String trimmed = "1:\n  enabled: false\n";
        write("punish_gui.yml", trimmed);

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.PUNISH_GUI, dataFolder, LOGGER);

        assertFalse(update.isChanged());
        assertEquals(trimmed, read("punish_gui.yml"));
    }

    @Test
    void doesNotResurrectEntriesDeletedFromADynamicSection() throws IOException {
        write("updater-dynamic.yml", "enabled: true\nslots:\n  0:\n    item: \"minecraft:lead\"\n");

        ConfigUpdater.update(dynamicFixture(), dataFolder, LOGGER);

        Map<?, ?> slots = section("updater-dynamic.yml", "slots");
        assertEquals(1, slots.size());
        assertTrue(slots.containsKey(0));
    }

    @Test
    void doesNotAddFieldsToEntriesInsideADynamicSection() throws IOException {
        write("updater-dynamic.yml", "enabled: true\nslots:\n  0:\n    item: \"minecraft:lead\"\n");

        ConfigUpdater.update(dynamicFixture(), dataFolder, LOGGER);

        Map<?, ?> slots = section("updater-dynamic.yml", "slots");
        Map<?, ?> slot = (Map<?, ?>) slots.get(0);
        assertEquals(1, slot.size());
        assertFalse(slot.containsKey("lore"));
    }

    @Test
    void stillAddsAMissingDynamicSectionWholesale() throws IOException {
        write("updater-dynamic.yml", "enabled: true\n");

        ConfigUpdater.update(dynamicFixture(), dataFolder, LOGGER);

        assertEquals(2, section("updater-dynamic.yml", "slots").size());
    }

    @Test
    void addsMissingKeysToFixedSectionsBesideADynamicOne() throws IOException {
        write("updater-dynamic.yml", "enabled: true\nslots:\n  0:\n    item: \"x\"\ndisplay:\n  title: \"Mine\"\n");

        ConfigUpdater.update(dynamicFixture(), dataFolder, LOGGER);

        assertEquals(true, valueAt("updater-dynamic.yml", "display", "enabled"));
        assertEquals("Mine", valueAt("updater-dynamic.yml", "display", "title"));
    }

    @Test
    void doesNotMergeIntoAUserShortenedList() throws IOException {
        write("updater-dynamic.yml", "display:\n  lines:\n    - \"only mine\"\n");

        ConfigUpdater.update(dynamicFixture(), dataFolder, LOGGER);

        Map<String, Object> display = section("updater-dynamic.yml", "display");
        assertEquals(1, ((java.util.List<?>) display.get("lines")).size());
    }

    @Test
    void insertsAMissingKeyInPackagedOrderNotAtTheEnd() throws IOException {
        write("updater-dynamic.yml", "enabled: true\nfooter: \"bye\"\n");

        ConfigUpdater.update(dynamicFixture(), dataFolder, LOGGER);

        String result = read("updater-dynamic.yml");
        assertTrue(result.indexOf("slots:") > result.indexOf("enabled:"));
        assertTrue(result.indexOf("slots:") < result.indexOf("footer:"));
    }

    @Test
    void leavesUserEditedListsAlone() throws IOException {
        write("config.yml", "muted_commands:\n  - \"msg\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        Yaml yaml = new Yaml();
        Map<?, ?> loaded = yaml.load(read("config.yml"));
        assertEquals(1, ((java.util.List<?>) loaded.get("muted_commands")).size());
    }

    @Test
    void addsTheRedactedCommandsKeyToAnExistingConfig() throws IOException {
        write("config.yml", "muted_commands:\n- \"msg\"\ncommands:\n  modl: \"modl\"\n");

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        Map<?, ?> loaded = new Yaml().load(read("config.yml"));
        assertTrue(update.getAddedPaths().contains("redacted_commands"));
        assertEquals(Arrays.asList(), loaded.get("redacted_commands"));
        assertEquals(Arrays.asList("msg"), loaded.get("muted_commands"));
    }

    @Test
    void keepsTheUsersRedactedCommands() throws IOException {
        write("config.yml", "redacted_commands:\n  - \"pin\"\n  - \"bank setpin\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        Map<?, ?> loaded = new Yaml().load(read("config.yml"));
        assertEquals(Arrays.asList("pin", "bank setpin"), loaded.get("redacted_commands"));
    }

    @Test
    void keepsUnknownUserKeys() throws IOException {
        write("config.yml", "locale: \"en_US\"\nmy_custom_key: 42\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        Yaml yaml = new Yaml();
        Map<?, ?> loaded = yaml.load(read("config.yml"));
        assertEquals(42, loaded.get("my_custom_key"));
    }

    @Test
    void leavesAnUnparseableFileUntouched() throws IOException {
        String broken = "locale: \"en_US\n  bad: [";
        write("config.yml", broken);

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertFalse(update.isChanged());
        assertEquals(broken, read("config.yml"));
    }

    @Test
    void writesABackupBeforeChangingAFile() throws IOException {
        write("config.yml", "locale: \"en_US\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertTrue(Files.exists(dataFolder.resolve("config.yml.bak")));
        assertEquals("locale: \"en_US\"\n", read("config.yml.bak"));
    }

    @Test
    void anOwnerOnlyFileAndItsBackupStayOwnerOnlyAfterAnUpdate() throws IOException {
        assumeTrue(Files.getFileStore(dataFolder).supportsFileAttributeView(PosixFileAttributeView.class));
        write("config.yml", "locale: \"en_US\"\n");
        Files.setPosixFilePermissions(dataFolder.resolve("config.yml"), PosixFilePermissions.fromString("rw-------"));

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertTrue(update.isChanged());
        assertEquals("rw-------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(dataFolder.resolve("config.yml"))));
        assertEquals("rw-------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(dataFolder.resolve("config.yml.bak"))));
    }

    @Test
    void handlesWindowsLineEndings() throws IOException {
        write("config.yml", "locale: \"en_US\"\r\ndebug: true\r\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        Yaml yaml = new Yaml();
        Map<?, ?> loaded = yaml.load(read("config.yml"));
        assertEquals(true, loaded.get("debug"));
        assertEquals("en_US", loaded.get("locale"));
    }

    @Test
    void reindentsInsertedChildrenToMatchTheUserFile() throws IOException {
        write("config.yml", "server:\n    name: \"Mine\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertEquals(false, valueAt("config.yml", "server", "query_mojang"));
        assertTrue(read("config.yml").contains("    query_mojang: false"));
    }

    @Test
    void everyPackagedDefaultSurvivesARoundTrip() throws IOException {
        for (ManagedConfig config : new ManagedConfig[]{
                CoreManagedConfigs.CONFIG, CoreManagedConfigs.CONNECTION,
                CoreManagedConfigs.PUNISH_GUI, CoreManagedConfigs.REPORT_GUI}) {
            ConfigUpdater.update(config, dataFolder, LOGGER);
            ConfigUpdate second = ConfigUpdater.update(config, dataFolder, LOGGER);
            assertFalse(second.isChanged(), config.getFileName() + " was changed on a second pass");
        }
    }

    @Test
    void refusesToTouchAFlowMappingParent() throws IOException {
        String original = "server: {name: \"x\"}\n";
        write("config.yml", original);

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertFalse(update.isChanged());
        assertEquals(original, read("config.yml"));
    }

    @Test
    void refusesToTouchAFileWithDuplicateKeys() throws IOException {
        String original = "locale: \"en_US\"\nserver:\n  name: \"a\"\nserver:\n  name: \"b\"\n";
        write("config.yml", original);

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertFalse(update.isChanged());
        assertEquals(original, read("config.yml"));
    }

    @Test
    void repeatedWordsInsideABlockScalarAreNotDuplicateKeys() throws IOException {
        write("config.yml", "locale: \"en_US\"\nmy_notes: |-\n  Note: first\n\n  Note: second\nserver:\n  name: \"Mine\"\n");

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertTrue(update.getAddedPaths().contains("debug"));
        assertTrue(update.getAddedPaths().contains("server.query_mojang"));
        Map<?, ?> loaded = new Yaml().load(read("config.yml"));
        assertEquals("Note: first\n\nNote: second", loaded.get("my_notes"));
        assertEquals(false, valueAt("config.yml", "server", "query_mojang"));
    }

    @Test
    void fieldsSharedByListItemsAreNotDuplicateKeys() throws IOException {
        write("config.yml", "locale: \"en_US\"\nmy_servers:\n  - name: \"a\"\n    port: 1\n  - name: \"b\"\n    port: 2\n");

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertTrue(update.getAddedPaths().contains("debug"));
        Map<?, ?> loaded = new Yaml().load(read("config.yml"));
        assertEquals(2, ((List<?>) loaded.get("my_servers")).size());
    }

    @Test
    void refusesToTouchAnAliasedParent() throws IOException {
        String original = "base: &b\n  name: \"x\"\nserver: *b\n";
        write("config.yml", original);

        RecordingPluginLogger logger = new RecordingPluginLogger();

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, logger);

        assertFalse(update.isChanged());
        assertEquals(original, read("config.yml"));
        assertEquals(1, logger.warnings().size(), logger.warnings().toString());
        assertTrue(logger.warnings().get(0).startsWith("[config] Could not safely add "), logger.warnings().get(0));
        assertFalse(Files.exists(dataFolder.resolve("config.yml.bak")));
    }

    @Test
    void entriesTheOwnerRemovedFromAnOwnListStayRemoved() throws IOException {
        write("config.yml", """
                live_moderation:
                  private_message_commands:
                    msg: 2
                punishment_type_items_by_ordinal:
                  0: "minecraft:stone"
                """);

        ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertTrue(update.getAddedPaths().contains("debug"));
        assertEquals(Collections.singletonMap("msg", 2), valueAt("config.yml", "live_moderation", "private_message_commands"));
        Map<?, ?> loaded = new Yaml().load(read("config.yml"));
        assertEquals(Collections.singletonMap(0, "minecraft:stone"), loaded.get("punishment_type_items_by_ordinal"));
    }

    @Test
    void anOwnListTheOwnerEmptiedStaysEmpty() throws IOException {
        for (String empty : Arrays.asList("", " {}")) {
            write("config.yml", "live_moderation:\n  private_message_commands:" + empty + "\n");

            ConfigUpdate update = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

            assertTrue(update.getAddedPaths().contains("debug"), "nothing was added beside '" + empty + "'");
            assertEquals(empty.isEmpty() ? null : Collections.emptyMap(),
                    valueAt("config.yml", "live_moderation", "private_message_commands"));
        }
    }

    @Test
    void anOwnListThatIsMissingIsWrittenAgain() throws IOException {
        write("config.yml", "locale: \"en_US\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertEquals(((Map<?, ?>) packagedDefaults(CoreManagedConfigs.CONFIG).get("live_moderation")).get("private_message_commands"),
                valueAt("config.yml", "live_moderation", "private_message_commands"));
    }

    @Test
    void fillsInChildrenOfAParentTheOwnerEmptied() throws IOException {
        write("config.yml", "realtime:\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertEquals(true, valueAt("config.yml", "realtime", "enabled"));
    }

    @Test
    void isIdempotentOnAHandEditedFile() throws IOException {
        write("config.yml", "# mine\nlocale: \"de_DE\"\nserver:\n  name: \"Mine\"\n");

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);
        String afterFirst = read("config.yml");
        ConfigUpdate second = ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertFalse(second.isChanged());
        assertEquals(afterFirst, read("config.yml"));
    }

    @Test
    void keepsTheOriginalBackupAcrossRepeatedUpgrades() throws IOException {
        String original = "locale: \"en_US\"\n";
        write("config.yml", original);

        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);
        Files.write(dataFolder.resolve("config.yml"),
                "locale: \"en_US\"\n".getBytes(StandardCharsets.UTF_8));
        ConfigUpdater.update(CoreManagedConfigs.CONFIG, dataFolder, LOGGER);

        assertEquals(original, read("config.yml.bak"));
    }

    @Test
    void restoresEveryRemovedPathInEveryShippedFile() throws IOException {
        for (ManagedConfig config : shippedConfigs()) {
            Map<Object, Object> packaged = packagedDefaults(config);
            for (String path : leafParentPaths(packaged, "")) {
                if (liesInADynamicSection(config, path)) continue;
                Path folder = Files.createTempDirectory("modl-config");
                Map<Object, Object> trimmed = deepCopy(packaged);
                removePath(trimmed, path);
                pruneEmptyMaps(trimmed);
                Files.createDirectories(folder.resolve(config.getFileName()).getParent());
                Files.write(folder.resolve(config.getFileName()),
                        blockYaml().dump(trimmed).getBytes(StandardCharsets.UTF_8));

                ConfigUpdater.update(config, folder, LOGGER);

                Map<Object, Object> result = new Yaml().load(new String(
                        Files.readAllBytes(folder.resolve(config.getFileName())), StandardCharsets.UTF_8));
                assertEquals(packaged, result,
                        config.getFileName() + " did not recover after removing " + path);
            }
        }
    }

    private static boolean liesInADynamicSection(ManagedConfig config, String path) {
        for (int dot = path.indexOf('.'); dot >= 0; dot = path.indexOf('.', dot + 1)) {
            if (config.getSchema().isDynamic(path.substring(0, dot))) return true;
        }
        return false;
    }

    private static Yaml blockYaml() {
        org.yaml.snakeyaml.DumperOptions options = new org.yaml.snakeyaml.DumperOptions();
        options.setDefaultFlowStyle(org.yaml.snakeyaml.DumperOptions.FlowStyle.BLOCK);
        return new Yaml(options);
    }

    private static List<ManagedConfig> shippedConfigs() {
        return Arrays.asList(CoreManagedConfigs.CONFIG, CoreManagedConfigs.CONNECTION);
    }

    private static Map<Object, Object> packagedDefaults(ManagedConfig config) throws IOException {
        try (java.io.InputStream stream =
                     ConfigUpdaterTest.class.getResourceAsStream(config.getResourcePath())) {
            return new Yaml().load(stream);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> leafParentPaths(Map<Object, Object> source, String parent) {
        List<String> paths = new java.util.ArrayList<>();
        for (Map.Entry<Object, Object> entry : source.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String path = parent.isEmpty() ? key : parent + "." + key;
            paths.add(path);
            if (entry.getValue() instanceof Map) {
                paths.addAll(leafParentPaths((Map<Object, Object>) entry.getValue(), path));
            }
        }
        return paths;
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> deepCopy(Map<Object, Object> source) {
        Map<Object, Object> copy = new java.util.LinkedHashMap<>();
        for (Map.Entry<Object, Object> entry : source.entrySet()) {
            copy.put(entry.getKey(), entry.getValue() instanceof Map
                    ? deepCopy((Map<Object, Object>) entry.getValue())
                    : entry.getValue());
        }
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static void pruneEmptyMaps(Map<Object, Object> target) {
        target.entrySet().removeIf(entry -> {
            if (!(entry.getValue() instanceof Map)) return false;
            Map<Object, Object> child = (Map<Object, Object>) entry.getValue();
            pruneEmptyMaps(child);
            return child.isEmpty();
        });
    }

    @SuppressWarnings("unchecked")
    private static void removePath(Map<Object, Object> target, String path) {
        int dot = path.indexOf('.');
        String head = dot < 0 ? path : path.substring(0, dot);
        Object key = null;
        for (Object candidate : target.keySet()) {
            if (String.valueOf(candidate).equals(head)) {
                key = candidate;
                break;
            }
        }
        if (key == null) return;
        if (dot < 0) {
            target.remove(key);
            return;
        }
        Object child = target.get(key);
        if (child instanceof Map) removePath((Map<Object, Object>) child, path.substring(dot + 1));
    }

    private static ManagedConfig dynamicFixture() {
        return ManagedConfig.of("updater-dynamic.yml", ConfigSchema.withDynamicSections("slots"));
    }

    private void write(String name, String content) throws IOException {
        Path file = dataFolder.resolve(name);
        Files.createDirectories(file.getParent());
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
    }

    private String read(String name) throws IOException {
        return new String(Files.readAllBytes(dataFolder.resolve(name)), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> section(String file, String key) throws IOException {
        Map<String, Object> loaded = new Yaml().load(read(file));
        return (Map<String, Object>) loaded.get(key);
    }

    private Object valueAt(String file, String parent, String key) throws IOException {
        return section(file, parent).get(key);
    }
}
