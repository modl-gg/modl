package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.PlatformMessaging;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.config.ConfigManager.ChatManagementConfig;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatManagementService;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatCommandClearTest {
    private final FakePlatform platform = new FakePlatform();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final ChatCommand command = new ChatCommand(platform, cache, new LocaleManager(),
            new StaffChatToggle(new StaffChatService(registry), StaffChatConfig.packagedDefaults(), new LocaleManager()),
            new ChatManagementService(cache.getCooldowns()), ChatManagementConfig.packagedDefaults());

    @Test
    void theBlankLinesReachOnlyPlayersAndOnlyTheClearedLineIsBroadcast() {
        FakeCommandActor console = FakeCommandActor.console();

        command.clear(console, "600");
        command.clear(console, null);

        assertEquals(Arrays.asList(ChatManagementConfig.MAX_CLEAR_LINES, 100), platform.chatClears());
        assertEquals(2, platform.broadcasts().size(), platform.broadcasts().toString());
        for (String broadcast : platform.broadcasts()) {
            assertFalse(broadcast.contains("\n"), broadcast);
            assertTrue(broadcast.replaceAll("&.|§.", "").contains("[Console: cleared chat]"), broadcast);
        }
    }

    @Test
    void blankLinesHoldExactlyTheRequestedNewlines() {
        assertEquals(String.join("", Collections.nCopies(3, "\n")), PlatformMessaging.blankLines(3));
        assertEquals("", PlatformMessaging.blankLines(0));
    }
}
