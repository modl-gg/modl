package gg.modl.minecraft.core.command.modl;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.command.punishment.PunishmentActionCommand;
import gg.modl.minecraft.core.chat.ChatMessageCache;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import revxrsal.commands.command.ExecutableCommand;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModlHelpCommandTest {
    private static final String PANEL_LOGIN = "/modl panel ";
    private static final String PLAYER_PAGES = "2";
    private static final String MODERATOR_PERMISSION = "staff.modactions";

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
        String help = everyPage(staffMember(), "modl");

        assertTrue(help.contains(PANEL_LOGIN), help);
    }

    @Test
    void theConsoleIsNotShownThePanelLogin() {
        String help = consoleHelp("modl");

        assertFalse(help.contains(PANEL_LOGIN), help);
    }

    @Test
    void theConsoleSeesTheCommandsItCanRunAndNoPlayerOnlyOnes() {
        String help = consoleHelp("modl");

        for (String usage : Arrays.asList("/inspect <player> [-p] ", "/punish <player> [type] [reason] ",
                "/unban <player|id> [reason] ", "/unmute <player|id> [reason] ", "/pardon <player|id> [reason] ",
                "/warn <player> <reason> [-s] ", "/freeze <player> ", "/replay <", "/voiceclip status <player> ",
                "/watchplayer <player> ", "/modl reload ", "/modl import ", "/modl status ")) {
            assertTrue(help.contains(usage), usage + " is missing in " + help);
        }
        for (String usage : Arrays.asList("/iammuted ", "/tclaim ", "/modl link ", "/staffmenu ", "/staffmode ",
                "/localchat ", "/hackreport ")) {
            assertFalse(help.contains(usage), usage + " is shown in " + help);
        }
        assertFalse(help.contains("{command}"), help);
    }

    @Test
    void everyRegisteredCommandHasAHelpEntryWithTextAndEveryEntryHasACommand() {
        List<Class<?>> described = new ArrayList<>();
        for (ModlHelpCommand.Entry entry : ModlHelpCommand.ENTRIES) {
            described.add(entry.getCommand());
            String key = "help." + entry.getLocaleKey();
            assertTrue(loader.getLocaleManager().hasMessage(key + ".usage"), key + ".usage");
            assertTrue(loader.getLocaleManager().hasMessage(key + ".description"), key + ".description");
            assertTrue(isRegistered(entry), entry.getLocaleKey() + " describes no registered command");
        }

        for (ExecutableCommand<?> command : loader.getLamp().registry()) {
            Class<?> declaring = command.function().method().getDeclaringClass();
            if (declaring == PunishmentActionCommand.class || declaring == ModlHelpCommand.class) continue;
            assertTrue(described.contains(declaring), command.path() + " has no help entry");
        }
    }

    @Test
    void staffSeeOnlyTheCommandsTheirPermissionsAllow() {
        String helper = everyPage(staffMember(), "modl");
        String moderator = everyPage(staffMember(MODERATOR_PERMISSION), "modl");

        for (String usage : Arrays.asList("/replay ", "/freeze ", "/vanish ", "/modl reload ", "/modl status ")) {
            assertFalse(helper.contains(usage), usage + " is shown in " + helper);
        }
        for (String usage : Arrays.asList("/replay ", "/freeze <player> ", "/vanish ")) {
            assertTrue(moderator.contains(usage), usage + " is missing in " + moderator);
        }
    }

    @Test
    void punishIsShownOnlyToStaffWhoMayApplyOneOfTheConfiguredTypes() {
        PluginServices.punishmentTypes().update(Collections.singletonList(new PunishmentTypesResponse.PunishmentTypeData(
                "Cheating", "GAMEPLAY", "", "", null, null, null, null, null, null, null, null, 8, 8, true, null, false)));

        String withTheType = everyPage(staffMember("punishment.apply.8"), "modl");
        String withoutAType = everyPage(staffMember(MODERATOR_PERMISSION), "modl");

        assertTrue(withTheType.contains("/punish "), withTheType);
        assertFalse(withoutAType.contains("/punish "), withoutAType);
    }

    @Test
    void commandsAreShownUnderTheirConfiguredNamesAndDisabledOnesAreLeftOut() throws IOException {
        loader.shutdown();
        TempConfigs.write(dataDirectory.resolve("config.yml"), "commands:", "  modl: \"moderation|modl\"",
                "  report: \"tell|report\"", "  voiceclip: \"clip\"", "  ban: \"\"");
        loadCommands();

        String help = consoleHelp("moderation");
        String playerHelp = everyPage(player(), "moderation");

        assertTrue(playerHelp.contains("/tell <player> "), playerHelp);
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
        return everyPage(FakeCommandActor.console(), command);
    }

    private String everyPage(FakeCommandActor actor, String command) {
        int page = 1;
        platform.lamp().dispatch(actor, command + " help " + page);
        while (repliesOf(actor).contains("/" + command + " help " + (page + 1))) {
            page++;
            platform.lamp().dispatch(actor, command + " help " + page);
        }
        return repliesOf(actor);
    }

    private boolean isRegistered(ModlHelpCommand.Entry entry) {
        for (ExecutableCommand<?> command : loader.getLamp().registry()) {
            if (entry.describes(command)) return true;
        }
        return false;
    }

    private FakeCommandActor staffMember(String... permissions) {
        UUID uuid = UUID.randomUUID();
        loader.getCache().cacheStaffPermissions(uuid, "Helper", "helper", "Helper", null, Arrays.asList(permissions));
        return new FakeCommandActor(uuid, "Helper");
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
