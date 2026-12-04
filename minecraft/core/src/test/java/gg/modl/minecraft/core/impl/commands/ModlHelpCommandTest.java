package gg.modl.minecraft.core.impl.commands;

import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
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

        assertTrue(repliesOf(player).contains("/claimticket <id> <key> "), repliesOf(player));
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
        loader.getCache().cacheStaffPermissions(uuid, "Helper", "helper", "Helper", Collections.<String>emptyList());
        FakeCommandActor staff = new FakeCommandActor(uuid, "Helper");

        platform.lamp().dispatch(staff, "modl help 1");
        platform.lamp().dispatch(staff, "modl help 2");

        assertTrue(repliesOf(staff).contains(PANEL_LOGIN), repliesOf(staff));
    }

    @Test
    void theConsoleIsNotShownThePanelLogin() {
        FakeCommandActor console = new FakeCommandActor(new UUID(0, 0), "CONSOLE");
        platform.addConsoleSender(console);

        for (int page = 1; page <= 4; page++) {
            platform.lamp().dispatch(console, "modl help " + page);
        }

        assertFalse(repliesOf(console).contains(PANEL_LOGIN), repliesOf(console));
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

    private String error(String key, Map<String, String> values) {
        return loader.getLocaleManager().getMessageWithPlayerText(key, Collections.<String, String>emptyMap(), values);
    }

    private static FakeCommandActor player() {
        return new FakeCommandActor(UUID.randomUUID(), "Player");
    }

    private static String repliesOf(FakeCommandActor actor) {
        return String.join("\n", actor.messages()) + "\n" + String.join("\n", actor.errors());
    }
}
