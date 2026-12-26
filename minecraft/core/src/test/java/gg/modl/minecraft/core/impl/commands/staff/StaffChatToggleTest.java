package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.config.ConfigManager.ChatManagementConfig;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatManagementService;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class StaffChatToggleTest {
    private static final StaffChatConfig ENABLED = new StaffChatConfig(true, "#", "{message}");
    private static final StaffChatConfig DISABLED = new StaffChatConfig(false, "#", "{message}");

    private final UUID staff = UUID.randomUUID();
    private final FakeCommandActor actor = new FakeCommandActor(staff, "Staff");
    private final FakePlatform platform = new FakePlatform();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final StaffChatService service = new StaffChatService(registry);
    private final MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);

    @BeforeEach
    void staffIsOnline() {
        registry.createProfile(staff, PlayerConnection.of(new Object()));
    }

    @Test
    void bothCommandsSwitchTheSameMode() {
        chat(ENABLED).staff(actor);
        staffChat(ENABLED).staffChat(actor, null);

        assertEquals(Arrays.asList("staff_chat.enabled", "staff_chat.disabled"), actor.messages());
        assertFalse(service.isInStaffChat(staff));
    }

    @Test
    void bothCommandsRefuseWhileTheFeatureIsOff() {
        chat(DISABLED).staff(actor);
        staffChat(DISABLED).staffChat(actor, null);
        staffChat(DISABLED).staffChat(actor, "hello");

        assertEquals(Collections.nCopies(3, "staff_chat.feature_disabled"), actor.messages());
        assertEquals(Collections.emptyList(), platform.staffBroadcasts());
        assertFalse(service.isInStaffChat(staff));
    }

    @Test
    void theConsoleHasNoStaffChatMode() {
        FakeCommandActor console = FakeCommandActor.console();

        chat(ENABLED).staff(console);
        staffChat(ENABLED).staffChat(console, null);

        assertEquals(Collections.nCopies(2, "general.players_only"), console.messages());
    }

    private ChatCommand chat(StaffChatConfig config) {
        return new ChatCommand(platform, cache, locale, toggle(config), new ChatManagementService(cache.getCooldowns()),
                ChatManagementConfig.packagedDefaults());
    }

    private StaffChatCommand staffChat(StaffChatConfig config) {
        return new StaffChatCommand(platform, cache, locale, config, toggle(config));
    }

    private StaffChatToggle toggle(StaffChatConfig config) {
        return new StaffChatToggle(service, config, locale);
    }
}
