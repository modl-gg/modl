package gg.modl.minecraft.core.session;

import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerSwitchServiceTest {
    private static final String SWITCHED = "switched";

    private final UUID staff = UUID.randomUUID();
    private final UUID player = UUID.randomUUID();
    private final Set<UUID> verified = new HashSet<>();
    private final List<String> reported = new ArrayList<>();
    private final FakePlatform platform = new FakePlatform();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final ServerSwitchService switches = new ServerSwitchService(
            TestHttpClients.connected(new FakeModlHttpClient() {
                @Override
                public CompletableFuture<Void> updatePlayerServer(String minecraftUuid, String serverName) {
                    reported.add(minecraftUuid + "->" + serverName);
                    return CompletableFuture.completedFuture(null);
                }
            }), cache, new MapLocaleManager().put("staff_notifications.switch", SWITCHED), platform, verified::contains);

    ServerSwitchServiceTest() {
        cache.cacheStaffPermissions(staff, "Mod", "staff-1", "Moderator", null, Collections.<String>emptyList());
    }

    @Test
    void anUnverifiedStaffMemberSwitchesQuietlyButTheirServerIsReported() {
        switches.handleServerSwitch(staff, "Mod", "survival");

        assertEquals(Collections.emptyList(), platform.staffBroadcasts());
        assertEquals(Collections.singletonList(staff + "->survival"), reported);
    }

    @Test
    void aVerifiedStaffMemberIsAnnounced() {
        verified.add(staff);

        switches.handleServerSwitch(staff, "Mod", "survival");

        assertEquals(Collections.singletonList(SWITCHED), platform.staffBroadcasts());
        assertEquals(Collections.singletonList(staff + "->survival"), reported);
    }

    @Test
    void aPlayerIsReportedAndNeverAnnounced() {
        switches.handleServerSwitch(player, "Alex", "survival");

        assertEquals(Collections.emptyList(), platform.staffBroadcasts());
        assertEquals(Collections.singletonList(player + "->survival"), reported);
    }
}
