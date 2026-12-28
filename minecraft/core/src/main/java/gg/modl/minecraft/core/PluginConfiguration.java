package gg.modl.minecraft.core;

import gg.modl.minecraft.core.chat.PrivateMessageCommands;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.core.config.PackagedConfig;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.YamlValues;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PluginConfiguration {
    private static final String LOCALE = "locale";
    private static final String SERVER = "server";
    private static final String SERVER_NAME = "name";
    private static final String LOCALE_CONFIG = "locale_config";
    private static final String DEFAULTS_APPLY = "the defaults apply";
    private static final String UPDATE_CHECKER = "update_checker";
    private static final String ENABLED = "enabled";
    private static final String INSTALL = "install";
    private static final String COMMANDS = "commands";
    private static final String MUTED_COMMANDS = "muted_commands";
    private static final String REDACTED_COMMANDS = "redacted_commands";
    private static final String LOGGING = "logging";
    private static final String LIVE_MODERATION = "live_moderation";
    private static final String PRIVATE_MESSAGE_COMMANDS = "private_message_commands";
    private static final String LOG_CHAT = "chat";
    private static final String LOG_COMMANDS = "commands";
    private static final String NEVER_LOGGED_COMMANDS = "never_logged_commands";
    private static final String COMMAND_SOURCES = "command_sources";
    private static final String COMMAND_BLOCKS = "command_blocks";
    private static final String EXECUTE_AS = "execute_as";

    private PluginConfiguration() {
    }

    public static String configuredLocale(RuntimeConfigSource config, PluginLogger logger) {
        return readLocaleFromConfig(config.root(), logger);
    }

    public static String defaultServerName() {
        return packagedText(PackagedConfig.section(SERVER).get(SERVER_NAME), SERVER + "." + SERVER_NAME);
    }

    public static String configuredServerName(Path dataDirectory, PluginLogger logger) {
        return readServerNameFromConfig(RuntimeConfigSource.readOrEmpty(dataDirectory).root(), logger);
    }

    static String readServerNameFromConfig(Map<String, Object> config, PluginLogger logger) {
        String shipped = defaultServerName();
        Object server = config.get(SERVER);
        Object configured = server instanceof Map ? ((Map<?, ?>) server).get(SERVER_NAME) : null;
        if (configured == null) return shipped;
        if (configured instanceof String && !((String) configured).trim().isEmpty()) return ((String) configured).trim();
        logger.warning(SERVER + "." + SERVER_NAME + " in config.yml must be a server name; using " + shipped + ".");
        return shipped;
    }

    public static boolean updateChecksEnabled(Path dataDirectory, PluginLogger logger) {
        return loadUpdateCheckerConfig(RuntimeConfigSource.readOrEmpty(dataDirectory).root(), logger).enabled;
    }

    public static boolean installsUpdates(Path dataDirectory, PluginLogger logger) {
        UpdateCheckerConfig config = loadUpdateCheckerConfig(RuntimeConfigSource.readOrEmpty(dataDirectory).root(), logger);
        return config.enabled && config.install;
    }

    static String readLocaleFromConfig(Map<String, Object> config, PluginLogger logger) {
        String shipped = packagedText(PackagedConfig.root().get(LOCALE), LOCALE);
        Object configured = config.get(LOCALE);
        if (configured == null) return shipped;
        if (configured instanceof String && !((String) configured).trim().isEmpty()) return ((String) configured).trim();
        logger.warning(LOCALE + " in config.yml must be a locale name; using " + shipped + ".");
        return shipped;
    }

    private static String packagedText(@Nullable Object value, String key) {
        if (value instanceof String && !((String) value).trim().isEmpty()) return (String) value;
        throw new IllegalStateException("The plugin jar's config.yml has no " + key);
    }

    private static boolean packagedSwitch(@Nullable Object value, String key) {
        if (value instanceof Boolean) return (Boolean) value;
        throw new IllegalStateException("The plugin jar's config.yml has no " + key);
    }

    static List<String> loadRedactedCommands(Map<String, Object> config, PluginLogger logger) {
        return commandList(config, REDACTED_COMMANDS, logger);
    }

    static List<String> loadMutedCommands(Map<String, Object> config, PluginLogger logger) {
        return commandList(config, MUTED_COMMANDS, logger);
    }

    static PrivateMessageCommands loadPrivateMessageCommands(Map<String, Object> config, PluginLogger logger) {
        String key = LIVE_MODERATION + "." + PRIVATE_MESSAGE_COMMANDS;
        Object packaged = PackagedConfig.section(LIVE_MODERATION).get(PRIVATE_MESSAGE_COMMANDS);
        if (!(packaged instanceof Map)) throw new IllegalStateException("The plugin jar's config.yml has no " + key);
        Map<String, Object> live = sectionOf(config, LIVE_MODERATION, "private messages keep the default commands", logger);
        Object commands = live.containsKey(PRIVATE_MESSAGE_COMMANDS) ? live.get(PRIVATE_MESSAGE_COMMANDS) : packaged;
        if (commands == null) return PrivateMessageCommands.NONE;
        if (!(commands instanceof Map)) {
            logger.warning(key + " in config.yml must map each command to the word where its message starts; "
                    + "private messages keep the default commands.");
            commands = packaged;
        }
        Map<String, Integer> textWords = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) commands).entrySet()) {
            String command = String.valueOf(entry.getKey()).trim();
            int textWord = YamlValues.coerceInt(entry.getValue(), 0);
            if (command.isEmpty() || !PrivateMessageCommands.acceptsTextWord(textWord)) {
                logger.warning(key + "." + command + " in config.yml must be a word number from "
                        + PrivateMessageCommands.MIN_TEXT_WORD + " to " + PrivateMessageCommands.MAX_TEXT_WORD + "; it is skipped.");
                continue;
            }
            textWords.put(command, textWord);
        }
        return PrivateMessageCommands.of(textWords);
    }

    static LoggingConfig loadLoggingConfig(Map<String, Object> config, PluginLogger logger) {
        Map<String, Object> defaults = PackagedConfig.section(LOGGING);
        Map<String, Object> logging = sectionOf(config, LOGGING, "chat and command logging keep their defaults", logger);
        return new LoggingConfig(
                switchOf(logging, defaults, LOGGING, LOG_CHAT, logger),
                switchOf(logging, defaults, LOGGING, LOG_COMMANDS, logger),
                commandList(logging.containsKey(NEVER_LOGGED_COMMANDS) ? logging.get(NEVER_LOGGED_COMMANDS)
                        : defaults.get(NEVER_LOGGED_COMMANDS), LOGGING + "." + NEVER_LOGGED_COMMANDS, logger));
    }

    static CommandSourceSettings loadCommandSources(Map<String, Object> config, PluginLogger logger) {
        Map<String, Object> defaults = PackagedConfig.section(COMMAND_SOURCES);
        Map<String, Object> sources = sectionOf(config, COMMAND_SOURCES, "command blocks and /execute as stay off", logger);
        return new CommandSourceSettings(
                switchOf(sources, defaults, COMMAND_SOURCES, COMMAND_BLOCKS, logger),
                switchOf(sources, defaults, COMMAND_SOURCES, EXECUTE_AS, logger));
    }

    static Map<String, Object> localeConfig(Map<String, Object> config, PluginLogger logger) {
        return sectionOf(config, LOCALE_CONFIG, DEFAULTS_APPLY, logger);
    }

    private static Map<String, Object> sectionOf(Map<String, Object> config, String key, String consequence,
                                                 PluginLogger logger) {
        Object configured = config.get(key);
        if (configured == null) return Collections.emptyMap();
        if (!(configured instanceof Map)) {
            logger.warning(key + " in config.yml must be a section; " + consequence + ".");
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(YamlValues.stringKeyed((Map<?, ?>) configured));
    }

    private static boolean switchOf(Map<String, Object> section, Map<String, Object> defaults, String sectionKey, String key,
                                    PluginLogger logger) {
        String path = sectionKey + "." + key;
        boolean shipped = packagedSwitch(defaults.get(key), path);
        Object configured = section.get(key);
        if (configured == null) return shipped;
        Boolean switched = YamlValues.coerceBoolean(configured);
        if (switched != null) return switched;
        logger.warning(path + " in config.yml must be true or false; using " + shipped + ".");
        return shipped;
    }

    private static List<String> commandList(Map<String, Object> config, String key, PluginLogger logger) {
        Object configured = config.containsKey(key) ? config.get(key) : PackagedConfig.root().get(key);
        return commandList(configured, key, logger);
    }

    private static List<String> commandList(@Nullable Object configured, String key, PluginLogger logger) {
        if (configured == null) return Collections.emptyList();
        if (configured instanceof String) return Collections.singletonList((String) configured);
        if (!(configured instanceof List)) {
            logger.warning(key + " in config.yml must be a list of command names; it is treated as empty.");
            return Collections.emptyList();
        }
        List<String> commands = new ArrayList<>();
        for (Object command : (List<?>) configured) {
            if (command != null) commands.add(String.valueOf(command));
        }
        return Collections.unmodifiableList(commands);
    }

    static Map<String, String> loadCommandAliases(Map<String, Object> config, PluginLogger logger) {
        Map<String, String> aliases = packagedCommandAliases();
        for (Map.Entry<String, Object> entry : sectionOf(config, COMMANDS, DEFAULTS_APPLY, logger).entrySet()) {
            String names = YamlValues.coerceString(entry.getValue(), "");
            aliases.put(entry.getKey(), names.trim().isEmpty() ? "" : names);
        }
        return aliases;
    }

    private static Map<String, String> packagedCommandAliases() {
        Map<String, String> aliases = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : PackagedConfig.section(COMMANDS).entrySet()) {
            aliases.put(entry.getKey(), YamlValues.coerceString(entry.getValue(), ""));
        }
        return aliases;
    }

    static UpdateCheckerConfig loadUpdateCheckerConfig(Map<String, Object> config, PluginLogger logger) {
        Map<String, Object> configured = sectionOf(config, UPDATE_CHECKER, DEFAULTS_APPLY, logger);
        Map<String, Object> shipped = PackagedConfig.section(UPDATE_CHECKER);
        return new UpdateCheckerConfig(switchOf(configured, shipped, UPDATE_CHECKER, ENABLED, logger),
                switchOf(configured, shipped, UPDATE_CHECKER, INSTALL, logger));
    }

    static final class LoggingConfig {
        final boolean chat;
        final boolean commands;
        final List<String> neverLoggedCommands;

        LoggingConfig(boolean chat, boolean commands, List<String> neverLoggedCommands) {
            this.chat = chat;
            this.commands = commands;
            this.neverLoggedCommands = neverLoggedCommands;
        }
    }

    static final class UpdateCheckerConfig {
        final boolean enabled;
        final boolean install;

        private UpdateCheckerConfig(boolean enabled, boolean install) {
            this.enabled = enabled;
            this.install = install;
        }
    }
}
