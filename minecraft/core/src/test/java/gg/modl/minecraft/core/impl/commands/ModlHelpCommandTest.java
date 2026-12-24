package gg.modl.minecraft.core.impl.commands;

import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModlHelpCommandTest {
    private static final String PANEL_LOGIN = "/modl panel ";
    private static final String PLAYER_PAGES = "2";

    @TempDir
    Path dataDirectory;

    private final FakePlatform platform = new FakePlatform();
    private PluginLoader loader;

    @BeforeEach
    void loadCommands() {
        loader = PluginLoader.create(platform, dataDirectory, new ChatMessageCache(), () -> CoreState.RUNNING,
                new LoadedDriverLibraries(), false, false);
    }

    @AfterEach
    void unloadCommands() {
        loader.shutdown();
    }

    @Test
    void usageArgumentsThatLookLikeMarkupTagsAreShownLiterally() {
        FakeCommandActor player = player();

        platform.lamp().dispatch(player, "modl help 1");

        assertTrue(repliesOf(player).contains("/tclaim <id> <key> "), repliesOf(player));
    }

    @Test
    void aPlayerWithoutAStaffRoleIsNotShownThePanelLogin() {
        FakeCommandActor player = player();

        platform.lamp().dispatch(player, "modl help 1");
        platform.lamp().dispatch(player, "modl help " + PLAYER_PAGES);

        assertTrue(repliesOf(player).contains("/modl link <code> "), repliesOf(player));
        assertFalse(repliesOf(player).contains(PANEL_LOGIN), repliesOf(player));
    }

    @Test
    void aStaffMemberIsShownThePanelLogin() {
        UUID uuid = UUID.randomUUID();
        loader.getCache().cacheStaffPermissions(uuid, "Helper", "helper", "Helper", null, Collections.<String>emptyList());
        FakeCommandActor staff = new FakeCommandActor(uuid, "Helper");

        platform.lamp().dispatch(staff, "modl help 1");
        platform.lamp().dispatch(staff, "modl help 2");

        assertTrue(repliesOf(staff).contains(PANEL_LOGIN), repliesOf(staff));
    }

    @Test
    void theConsoleIsNotShownThePanelLogin() {
        FakeCommandActor console = FakeCommandActor.console();

        for (int page = 1; page <= 4; page++) {
            platform.lamp().dispatch(console, "modl help " + page);
        }

        assertFalse(repliesOf(console).contains(PANEL_LOGIN), repliesOf(console));
    }

    @Test
    void theConsoleSeesEveryCommandOfThePackagedConfiguration() {
        String help = consoleHelp("modl");

        for (String usage : Arrays.asList("/iammuted <player> ", "/tclaim <id> <key> ", "/modl link <code> ", "/staffmenu ",
                "/inspect <player> [-p] ", "/punish <player> [type] [reason] ", "/unmute <player> ", "/replay <",
                "/voiceclip status <player> ", "/watchplayer <player> ", "/modl reload ", "/modl status ")) {
            assertTrue(help.contains(usage), usage + " is missing in " + help);
        }
        assertFalse(help.contains("{command}"), help);
    }

    @Test
    void commandsAreShownUnderTheirConfiguredNamesAndDisabledOnesAreLeftOut() throws IOException {
        loader.shutdown();
        TempConfigs.write(dataDirectory.resolve("config.yml"), "commands:", "  modl: \"moderation|modl\"",
                "  report: \"tell|report\"", "  voiceclip: \"clip\"", "  ban: \"\"");
        loadCommands();

        String help = consoleHelp("moderation");

        assertTrue(help.contains("/tell <player> "), help);
        assertTrue(help.contains("/clip capture <player> <reason> "), help);
        assertTrue(help.contains("/moderation reload "), help);
        assertTrue(help.contains("/moderation help 2"), help);
        assertFalse(help.contains("/modl "), help);
        assertFalse(help.contains("/ban "), help);
    }

    @Test
    void aPageAfterTheLastIsRefusedWithTheLastPage() {
        FakeCommandActor player = player();

        platform.lamp().dispatch(player, "modl help 99");

        assertEquals(Collections.singletonList(error("command_errors.invalid_help_page",
                mapOf("page", "99", "pages", PLAYER_PAGES))), player.messages());
    }

    @Test
    void aPageBeforeTheFirstIsRefused() {
        FakeCommandActor player = player();

        platform.lamp().dispatch(player, "modl help 0");

        assertEquals(Collections.singletonList(error("command_errors.invalid_help_page",
                mapOf("page", "0", "pages", PLAYER_PAGES))), player.messages());
    }

    @Test
    void aPageThatIsNotAWholeNumberIsRefused() {
        FakeCommandActor player = player();

        platform.lamp().dispatch(player, "modl help abc");

        assertEquals(Collections.singletonList(error("command_errors.invalid_integer", mapOf("input", "abc"))),
                player.messages());
    }

    private String consoleHelp(String command) {
        FakeCommandActor console = FakeCommandActor.console();
        for (int page = 1; page <= 4; page++) platform.lamp().dispatch(console, command + " help " + page);
        return repliesOf(console);
    }

    private String error(String key, Map<String, String> values) {
        return loader.getLocaleManager().text(key, values).legacyText();
    }

    private static FakeCommandActor player() {
        return new FakeCommandActor(UUID.randomUUID(), "Player");
    }

    private static String repliesOf(FakeCommandActor actor) {
        return String.join("\n", actor.messages()) + "\n" + String.join("\n", actor.errors());
    }
}
