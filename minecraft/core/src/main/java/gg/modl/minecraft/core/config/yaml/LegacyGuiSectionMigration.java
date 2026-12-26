package gg.modl.minecraft.core.config.yaml;

import gg.modl.minecraft.core.util.DurableFiles;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.minecraft.core.util.YamlValues;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class LegacyGuiSectionMigration {
    private static final String CONFIG_FILE = CoreManagedConfigs.CONFIG.getFileName();
    private static final List<MenuSection> MENU_SECTIONS = Arrays.asList(
            new MenuSection("punish_gui", CoreManagedConfigs.PUNISH_GUI.getFileName(),
                    "Migrated punish GUI config from config.yml to punish_gui.yml"),
            new MenuSection("report_gui", CoreManagedConfigs.REPORT_GUI.getFileName(),
                    "Migrated report_gui from config.yml to report_gui.yml"));
    private static final String OBSOLETE_SECTION = "staff_members_menu";

    private final Path dataFolder;
    private final PluginLogger logger;

    public LegacyGuiSectionMigration(Path dataFolder, PluginLogger logger) {
        this.dataFolder = dataFolder;
        this.logger = logger;
    }

    public Set<String> filesLeftInConfigYml() {
        Path configFile = dataFolder.resolve(CONFIG_FILE);
        if (!Files.exists(configFile)) return Collections.emptySet();
        Set<String> left = new TreeSet<>();
        try {
            String text = new String(Files.readAllBytes(configFile), StandardCharsets.UTF_8);
            YamlDocument document = YamlDocument.parse(text);
            List<String> sections = legacySectionsOf(document);
            if (sections.isEmpty()) return left;
            for (MenuSection menu : MENU_SECTIONS) if (sections.contains(menu.key)) left.add(menu.fileName);
            if (move(configFile, document, YamlMappings.load(text), sections)) left.clear();
        } catch (IOException failure) {
            logger.warning("Failed to migrate GUI configs from config.yml: " + Throwables.describe(failure));
        }
        return left;
    }

    private boolean move(Path configFile, YamlDocument document, @Nullable Map<String, Object> values,
                         List<String> sections) throws IOException {
        if (values == null) return refuse(sections);

        Map<MenuSection, String> menuFiles = new LinkedHashMap<>();
        for (MenuSection menu : MENU_SECTIONS) {
            Object value = values.get(menu.key);
            if (!(value instanceof Map) || ((Map<?, ?>) value).isEmpty() || Files.exists(dataFolder.resolve(menu.fileName))) continue;
            String content = contentOf(document, menu.key);
            if (!YamlValues.stringKeyed((Map<?, ?>) value).equals(YamlMappings.load(content))) {
                return refuse(Collections.singletonList(menu.key));
            }
            menuFiles.put(menu, content);
        }

        Map<String, Object> kept = new LinkedHashMap<>(values);
        kept.keySet().removeAll(sections);
        String rest = without(document, sections);
        if (!kept.equals(YamlMappings.load(rest))) return refuse(sections);

        ConfigUpdater.backUpOnce(configFile);
        for (Map.Entry<MenuSection, String> menuFile : menuFiles.entrySet()) {
            write(dataFolder.resolve(menuFile.getKey().fileName), menuFile.getValue());
            logger.info(menuFile.getKey().movedLine);
        }
        write(configFile, rest);
        logger.info("Removed migrated GUI sections from config.yml");
        return true;
    }

    private boolean refuse(List<String> sections) {
        logger.warning("Could not move " + String.join(", ", sections)
                + " out of config.yml safely; leaving config.yml as it is.");
        return false;
    }

    private static void write(Path file, String text) throws IOException {
        DurableFiles.replace(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> legacySectionsOf(YamlDocument document) {
        List<String> sections = new ArrayList<>();
        for (MenuSection menu : MENU_SECTIONS) if (document.find(menu.key) != null) sections.add(menu.key);
        if (document.find(OBSOLETE_SECTION) != null) sections.add(OBSOLETE_SECTION);
        return sections;
    }

    private static String contentOf(YamlDocument document, String section) {
        YamlEntry entry = document.find(section);
        if (entry == null) return "";
        List<String> content = new ArrayList<>(document.getLines().subList(entry.getBlockStart(), entry.getKeyLine()));
        int indent = document.childIndentOf(entry);
        for (String line : document.getLines().subList(entry.getKeyLine() + 1, entry.getSectionEnd())) {
            content.add(line.substring(Math.min(indent, YamlDocument.indentOf(line))));
        }
        return textOf(content, document.getLineEnding());
    }

    private static String without(YamlDocument document, List<String> sections) {
        List<String> kept = new ArrayList<>(document.getLines());
        for (String section : sections) {
            YamlEntry entry = YamlDocument.parse(String.join("\n", kept)).find(section);
            if (entry == null) continue;
            int start = entry.getBlockStart();
            kept.subList(start, entry.getSectionEnd()).clear();
            while (start > 0 && YamlDocument.isBlank(kept.get(start - 1))) kept.remove(--start);
        }
        return textOf(kept, document.getLineEnding());
    }

    private static String textOf(List<String> lines, String lineEnding) {
        int end = lines.size();
        while (end > 0 && YamlDocument.isBlank(lines.get(end - 1))) end--;
        return String.join(lineEnding, lines.subList(0, end)) + lineEnding;
    }

    private static final class MenuSection {
        private final String key;
        private final String fileName;
        private final String movedLine;

        private MenuSection(String key, String fileName, String movedLine) {
            this.key = key;
            this.fileName = fileName;
            this.movedLine = movedLine;
        }
    }
}
