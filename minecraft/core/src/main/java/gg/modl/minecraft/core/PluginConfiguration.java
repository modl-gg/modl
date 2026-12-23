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
    private static final String UPDATE_CHECKER = "update_checker";
    private static final String ENABLED = "enabled";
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
        Object configured = config.get(LIVE_MODERATION);
        if (configured != null && !(configured instanceof Map)) {
            logger.warning(LIVE_MODERATION + " in config.yml must be a section; private messages keep the default commands.");
        }
        Map<?, ?> live = configured instanceof Map ? (Map<?, ?>) configured : Collections.emptyMap();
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
            int textWord = YamlValues.toInt(entry.getValue(), 0);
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
        Object configured = config.get(LOGGING);
        Map<?, ?> logging = configured instanceof Map ? (Map<?, ?>) configured : Collections.emptyMap();
        if (configured != null && !(configured instanceof Map)) {
            logger.warning("logging in config.yml must be a section; chat and command logging keep their defaults.");
        }
        return new LoggingConfig(
                YamlValues.toBoolean(logging.get(LOG_CHAT), YamlValues.toBoolean(defaults.get(LOG_CHAT), true)),
                YamlValues.toBoolean(logging.get(LOG_COMMANDS), YamlValues.toBoolean(defaults.get(LOG_COMMANDS), true)),
                commandList(logging.containsKey(NEVER_LOGGED_COMMANDS) ? logging.get(NEVER_LOGGED_COMMANDS)
                        : defaults.get(NEVER_LOGGED_COMMANDS), LOGGING + "." + NEVER_LOGGED_COMMANDS, logger));
    }

    static CommandSourceSettings loadCommandSources(Map<String, Object> config, PluginLogger logger) {
        Map<String, Object> defaults = PackagedConfig.section(COMMAND_SOURCES);
        Object configured = config.get(COMMAND_SOURCES);
        Map<?, ?> sources = configured instanceof Map ? (Map<?, ?>) configured : Collections.emptyMap();
        if (configured != null && !(configured instanceof Map)) {
            logger.warning(COMMAND_SOURCES + " in config.yml must be a section; command blocks and /execute as stay off.");
        }
        return new CommandSourceSettings(
                commandSourceSwitch(sources, defaults, COMMAND_BLOCKS, logger),
                commandSourceSwitch(sources, defaults, EXECUTE_AS, logger));
    }

    private static boolean commandSourceSwitch(Map<?, ?> sources, Map<String, Object> defaults, String key,
                                               PluginLogger logger) {
        boolean shipped = packagedSwitch(defaults.get(key), COMMAND_SOURCES + "." + key);
        Object configured = sources.get(key);
        if (configured == null || configured instanceof Boolean) return configured == null ? shipped : (Boolean) configured;
        logger.warning(COMMAND_SOURCES + "." + key + " in config.yml must be true or false; using " + shipped + ".");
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

    @SuppressWarnings("unchecked")
    static Map<String, String> loadCommandAliases(Map<String, Object> config, PluginLogger logger) {
        Map<String, String> aliases = packagedCommandAliases();
        try {
            if (config.containsKey(COMMANDS)) {
                Map<String, Object> commands = (Map<String, Object>) config.get(COMMANDS);
                if (commands != null) {
                    for (Map.Entry<String, Object> entry : commands.entrySet()) {
                        Object rawValue = entry.getValue();
                        boolean disabled = rawValue == null || String.valueOf(rawValue).trim().isEmpty();
                        aliases.put(entry.getKey(), disabled ? "" : String.valueOf(rawValue));
                    }
                }
            }
        } catch (Exception e) {
            logger.warning("Failed to load command aliases from config: " + e.getMessage());
        }
        return aliases;
    }

    private static Map<String, String> packagedCommandAliases() {
        Map<String, String> aliases = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : PackagedConfig.section(COMMANDS).entrySet()) {
            aliases.put(entry.getKey(), entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
        }
        return aliases;
    }

    @SuppressWarnings("unchecked")
    static UpdateCheckerConfig loadUpdateCheckerConfig(Map<String, Object> config, PluginLogger logger) {
        boolean enabled = packagedSwitch(PackagedConfig.section(UPDATE_CHECKER).get(ENABLED), UPDATE_CHECKER + "." + ENABLED);

        try {
            if (config.containsKey(UPDATE_CHECKER)) {
                Object updateCheckerNode = config.get(UPDATE_CHECKER);
                if (updateCheckerNode instanceof Map) {
                    Map<String, Object> updateChecker = (Map<String, Object>) updateCheckerNode;

                    enabled = YamlValues.toBoolean(updateChecker.get(ENABLED), enabled);
                }
            }
        } catch (Exception e) {
            logger.warning("Failed to load update checker config: " + e.getMessage());
        }

        return new UpdateCheckerConfig(enabled);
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

        private UpdateCheckerConfig(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
