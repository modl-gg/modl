package gg.modl.minecraft.core;

import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.core.command.ConfiguredCommandAliases;
import gg.modl.minecraft.core.config.PackagedConfig;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginConfigurationDefaultsTest {
    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void commandAliasFallbacksAreTheShippedConfigYml() {
        Map<String, String> aliases = PluginConfiguration.loadCommandAliases(Collections.emptyMap(), logger);

        Map<String, Object> shipped = PackagedConfig.section("commands");
        assertEquals(shipped.keySet(), aliases.keySet());
        for (Map.Entry<String, Object> entry : shipped.entrySet()) {
            assertEquals(String.valueOf(entry.getValue()), aliases.get(entry.getKey()), entry.getKey());
        }
        assertEquals("replay", aliases.get("replay"));
        assertEquals("staffmode|modmode|sm|mm", aliases.get("staffmode"));
        assertEquals("staffmenu", aliases.get("staffmenu"));
    }

    @Test
    void everyShippedCommandNameIsAPlainLabelThatChatButtonsCanRun() {
        ConfiguredCommandAliases shipped = new ConfiguredCommandAliases(
                PluginConfiguration.loadCommandAliases(Collections.emptyMap(), logger));

        for (Map.Entry<String, Object> entry : PackagedConfig.section("commands").entrySet()) {
            for (String alias : String.valueOf(entry.getValue()).split("\\|")) {
                assertTrue(alias.matches("[a-z0-9_-]+"), entry.getKey() + " ships the command name " + alias);
            }
        }
        assertEquals("punishment-action", shipped.primaryAlias("punishment_action"));
    }

    @Test
    void aConfiguredAliasReplacesOnlyItsOwnFallback() {
        Map<String, Object> config = new HashMap<>();
        config.put("commands", Collections.singletonMap("ban", "ban|b"));

        Map<String, String> aliases = PluginConfiguration.loadCommandAliases(config, logger);

        assertEquals("ban|b", aliases.get("ban"));
        assertEquals("punish|p", aliases.get("punish"));
    }

    @Test
    void anEmptyAliasDisablesTheCommandWithoutAWarning() {
        Map<String, Object> commands = new HashMap<>();
        commands.put("ban", "");
        commands.put("mute", " ");
        commands.put("kick", null);

        Map<String, String> aliases = PluginConfiguration.loadCommandAliases(
                Collections.singletonMap("commands", commands), logger);
        ConfiguredCommandAliases configured = new ConfiguredCommandAliases(aliases);

        assertEquals("", aliases.get("ban"));
        assertEquals("", aliases.get("mute"));
        assertEquals("", aliases.get("kick"));
        assertFalse(configured.anyEnabled("ban", "mute", "kick"));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void mutedCommandsFallBackToTheShippedListWithTeamMessages() {
        List<String> muted = PluginConfiguration.loadMutedCommands(Collections.emptyMap(), logger);

        assertTrue(muted.containsAll(Arrays.asList("msg", "tell", "w", "me", "teammsg", "tm")));
        assertEquals(Collections.emptyList(),
                PluginConfiguration.loadMutedCommands(Collections.singletonMap("muted_commands", Collections.emptyList()), logger));
    }

    @Test
    void chatAndCommandLoggingAreOnByDefault() {
        PluginConfiguration.LoggingConfig logging = PluginConfiguration.loadLoggingConfig(Collections.emptyMap(), logger);

        assertTrue(logging.chat);
        assertTrue(logging.commands);
        assertEquals(Collections.emptyList(), logging.neverLoggedCommands);
    }

    @Test
    void eachLoggingSwitchIsReadOnItsOwn() {
        Map<String, Object> logging = new HashMap<>();
        logging.put("chat", false);
        logging.put("never_logged_commands", Arrays.asList("msg", "r"));

        PluginConfiguration.LoggingConfig loaded = PluginConfiguration.loadLoggingConfig(
                Collections.singletonMap("logging", logging), logger);

        assertFalse(loaded.chat);
        assertTrue(loaded.commands);
        assertEquals(Arrays.asList("msg", "r"), loaded.neverLoggedCommands);
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void anAbsentLocaleIsTheShippedLocale() {
        assertEquals(PackagedConfig.root().get("locale"),
                PluginConfiguration.readLocaleFromConfig(Collections.emptyMap(), logger));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aConfiguredLocaleIsRead() {
        assertEquals("de_DE", PluginConfiguration.readLocaleFromConfig(Collections.singletonMap("locale", "de_DE"), logger));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aLocaleThatIsNotANameFallsBackToTheShippedLocaleWithOneWarning() {
        String locale = PluginConfiguration.readLocaleFromConfig(Collections.singletonMap("locale", 1), logger);

        assertEquals(PackagedConfig.root().get("locale"), locale);
        assertEquals(Collections.singletonList("locale in config.yml must be a locale name; using " + locale + "."),
                logger.warnings());
    }

    @Test
    void theUpdateCheckerDefaultIsTheShippedValue() {
        Object shipped = PackagedConfig.section("update_checker").get("enabled");

        assertEquals(shipped, PluginConfiguration.loadUpdateCheckerConfig(Collections.emptyMap(), logger).enabled);
        assertFalse(PluginConfiguration.loadUpdateCheckerConfig(
                Collections.singletonMap("update_checker", Collections.singletonMap("enabled", false)), logger).enabled);
    }

    @Test
    void aSectionThatIsNoSectionIsReportedAndLeavesTheDefaults() {
        Map<String, Object> config = new HashMap<>();
        for (String section : Arrays.asList("commands", "locale_config", "update_checker", "logging", "live_moderation",
                "command_sources")) {
            config.put(section, "off");
        }

        assertEquals(PluginConfiguration.loadCommandAliases(Collections.emptyMap(), new RecordingPluginLogger()),
                PluginConfiguration.loadCommandAliases(config, logger));
        assertEquals(Collections.emptyMap(), PluginConfiguration.localeConfig(config, logger));
        assertTrue(PluginConfiguration.loadUpdateCheckerConfig(config, logger).enabled);
        assertTrue(PluginConfiguration.loadLoggingConfig(config, logger).chat);
        PluginConfiguration.loadPrivateMessageCommands(config, logger);
        assertFalse(PluginConfiguration.loadCommandSources(config, logger).isCommandBlocks());

        assertEquals(Arrays.asList(
                "commands in config.yml must be a section; the defaults apply.",
                "locale_config in config.yml must be a section; the defaults apply.",
                "update_checker in config.yml must be a section; the defaults apply.",
                "logging in config.yml must be a section; chat and command logging keep their defaults.",
                "live_moderation in config.yml must be a section; private messages keep the default commands.",
                "command_sources in config.yml must be a section; command blocks and /execute as stay off."), logger.warnings());
    }

    @Test
    void anEmptySectionLeavesTheDefaultsWithoutAWarning() {
        Map<String, Object> config = new HashMap<>();
        config.put("commands", null);
        config.put("logging", null);
        config.put("update_checker", null);

        assertEquals("ban", PluginConfiguration.loadCommandAliases(config, logger).get("ban"));
        assertTrue(PluginConfiguration.loadLoggingConfig(config, logger).commands);
        assertTrue(PluginConfiguration.loadUpdateCheckerConfig(config, logger).enabled);
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aQuotedSwitchWordCountsLikeTheBareOne() {
        Map<String, Object> sources = new HashMap<>();
        sources.put("command_blocks", "yes");
        sources.put("execute_as", "on");
        Map<String, Object> logging = new HashMap<>();
        logging.put("chat", "off");
        logging.put("commands", "no");

        CommandSourceSettings commandSources = PluginConfiguration.loadCommandSources(
                Collections.singletonMap("command_sources", sources), logger);
        PluginConfiguration.LoggingConfig loaded = PluginConfiguration.loadLoggingConfig(
                Collections.singletonMap("logging", logging), logger);

        assertTrue(commandSources.isCommandBlocks());
        assertTrue(commandSources.isExecuteAs());
        assertFalse(loaded.chat);
        assertFalse(loaded.commands);
        assertFalse(PluginConfiguration.loadUpdateCheckerConfig(
                Collections.singletonMap("update_checker", Collections.singletonMap("enabled", "false")), logger).enabled);
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aSwitchThatIsNoSwitchWordKeepsTheShippedValueWithAWarning() {
        Map<String, Object> sources = new HashMap<>();
        sources.put("command_blocks", "sometimes");

        assertFalse(PluginConfiguration.loadCommandSources(
                Collections.singletonMap("command_sources", sources), logger).isCommandBlocks());
        assertTrue(PluginConfiguration.loadLoggingConfig(
                Collections.singletonMap("logging", Collections.singletonMap("chat", 5)), logger).chat);

        assertEquals(Arrays.asList(
                "command_sources.command_blocks in config.yml must be true or false; using false.",
                "logging.chat in config.yml must be true or false; using true."), logger.warnings());
    }

    @Test
    void theLocaleConfigIsReadWithTextKeys() {
        Map<Object, Object> written = new HashMap<>();
        written.put("timezone", "UTC");
        written.put(1, "one");
        Map<String, Object> expected = new HashMap<>();
        expected.put("timezone", "UTC");
        expected.put("1", "one");

        assertEquals(expected, PluginConfiguration.localeConfig(Collections.singletonMap("locale_config", written), logger));
        assertEquals(Collections.emptyMap(), PluginConfiguration.localeConfig(Collections.emptyMap(), logger));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void theDefaultServerNameIsTheShippedServerName() {
        assertEquals(PackagedConfig.section("server").get("name"), PluginConfiguration.defaultServerName());
    }

    @Test
    void theConfiguredServerNameIsTrimmedAndUsedWithoutAWarning() {
        String name = PluginConfiguration.readServerNameFromConfig(
                Collections.singletonMap("server", Collections.singletonMap("name", "  s09-paper ")), logger);

        assertEquals("s09-paper", name);
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aMissingServerNameIsTheShippedNameWithoutAWarning() {
        assertEquals(PluginConfiguration.defaultServerName(),
                PluginConfiguration.readServerNameFromConfig(Collections.emptyMap(), logger));
        assertEquals(PluginConfiguration.defaultServerName(), PluginConfiguration.readServerNameFromConfig(
                Collections.singletonMap("server", Collections.singletonMap("query_mojang", true)), logger));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aBlankServerNameFallsBackToTheShippedNameWithOneWarning() {
        String name = PluginConfiguration.readServerNameFromConfig(
                Collections.singletonMap("server", Collections.singletonMap("name", " ")), logger);

        assertEquals(PluginConfiguration.defaultServerName(), name);
        assertEquals(Collections.singletonList("server.name in config.yml must be a server name; using " + name + "."),
                logger.warnings());
    }

    @Test
    void theServerNameIsReadFromTheConfigYmlInTheDataDirectory(@TempDir Path dataDirectory) throws IOException {
        Files.write(dataDirectory.resolve("config.yml"),
                "server:\n  name: \"s09-paper\"\n".getBytes(StandardCharsets.UTF_8));

        assertEquals("s09-paper", PluginConfiguration.configuredServerName(dataDirectory, logger));
    }

    @Test
    void bootReadersOfABrokenConfigYmlUseTheDefaultsAndLeaveTheNoticeToTheConfigManager(@TempDir Path dataDirectory)
            throws IOException {
        Files.write(dataDirectory.resolve("config.yml"), "server:\n  name: [broken\n".getBytes(StandardCharsets.UTF_8));

        assertEquals(PluginConfiguration.defaultServerName(), PluginConfiguration.configuredServerName(dataDirectory, logger));
        assertTrue(PluginConfiguration.updateChecksEnabled(dataDirectory, logger));
        assertTrue(logger.warnings().isEmpty(), String.valueOf(logger.warnings()));
    }
}
