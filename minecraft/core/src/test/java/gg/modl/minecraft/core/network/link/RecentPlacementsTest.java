package gg.modl.minecraft.core.network.link;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentPlacementsTest {
    private static final UUID PLAYER = UUID.randomUUID();

    private final RecentPlacements placements = new RecentPlacements();

    @Test
    void aPlayerWhoSwitchedServersIsRememberedOnBothNewestFirst() {
        placements.observe(at("lobby"), 1_000L);
        placements.observe(at("survival"), 2_000L);

        assertEquals(Arrays.asList("survival", "lobby"), placements.serversSince(PLAYER, 0L));
        assertEquals(Collections.singletonList("survival"), placements.serversSince(PLAYER, 1_500L));
    }

    @Test
    void aServerUnseenForLongerThanTheWindowIsForgotten() {
        placements.observe(at("lobby"), 1_000L);
        placements.observe(at("survival"), 1_000L + RecentPlacements.KEEP_MILLIS + 1L);

        assertEquals(Collections.singletonList("survival"), placements.serversSince(PLAYER, 0L));
    }

    @Test
    void aPlayerWhoLeftTheNetworkIsStillPlacedWithinTheWindow() {
        placements.observe(at("lobby"), 1_000L);
        placements.observe(Collections.<UUID, String>emptyMap(), 2_000L);

        assertEquals(Collections.singletonList("lobby"), placements.serversSince(PLAYER, 0L));
    }

    @Test
    void eachPlayerKeepsABoundedNumberOfServers() {
        for (int index = 0; index < RecentPlacements.MAX_SERVERS_PER_PLAYER + 3; index++) {
            placements.observe(at("server-" + index), 1_000L + index);
        }

        assertEquals(RecentPlacements.MAX_SERVERS_PER_PLAYER, placements.serversSince(PLAYER, 0L).size());
        assertTrue(placements.serversSince(PLAYER, 0L).contains("server-" + (RecentPlacements.MAX_SERVERS_PER_PLAYER + 2)));
    }

    private static Map<UUID, String> at(String server) {
        Map<UUID, String> online = new HashMap<>();
        online.put(PLAYER, server);
        return online;
    }
}
