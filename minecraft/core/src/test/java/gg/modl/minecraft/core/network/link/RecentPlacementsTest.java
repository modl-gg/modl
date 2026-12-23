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
    private static final long WINDOW = 120_000L;

    private long window = WINDOW;
    private final RecentPlacements placements = new RecentPlacements(() -> window);

    @Test
    void aPlayerWhoSwitchedServersIsRememberedOnBothNewestFirst() {
        moved("lobby", 1_000L);
        moved("survival", 2_000L);

        assertEquals(Arrays.asList("survival", "lobby"), placements.recentServers(PLAYER, 3_000L));
    }

    @Test
    void aServerLeftLongerThanTheVoiceWindowAgoIsForgotten() {
        moved("lobby", 1_000L);
        moved("survival", 2_000L);

        assertEquals(Collections.singletonList("survival"), placements.recentServers(PLAYER, 2_000L + WINDOW + 1L));
    }

    @Test
    void aPlayerStillOnAServerKeepsItHoweverLongAgoTheyArrived() {
        moved("lobby", 1_000L);

        assertEquals(Collections.singletonList("lobby"), placements.recentServers(PLAYER, 1_000L + 10 * WINDOW));
    }

    @Test
    void aPlayerWhoLeftTheNetworkIsForgottenAfterTheWindow() {
        moved("lobby", 1_000L);
        placements.changed(Collections.<UUID, String>emptyMap(), Collections.singletonList(PLAYER), 5_000L);

        assertEquals(Collections.singletonList("lobby"), placements.recentServers(PLAYER, 5_000L + WINDOW));
        placements.changed(Collections.<UUID, String>emptyMap(), Collections.<UUID>emptyList(), 5_000L + WINDOW + 1L);
        assertTrue(placements.recentServers(PLAYER, 5_000L + WINDOW + 1L).isEmpty());
    }

    @Test
    void aSnapshotEndsTheVisitOfEveryPlayerItNoLongerHolds() {
        moved("lobby", 1_000L);
        placements.replaced(Collections.<UUID, String>emptyMap(), 2_000L);

        assertTrue(placements.recentServers(PLAYER, 2_000L + WINDOW + 1L).isEmpty());
    }

    @Test
    void theWindowFollowsTheVoiceSettings() {
        moved("lobby", 1_000L);
        moved("survival", 2_000L);
        window = 30_000L;

        assertEquals(Collections.singletonList("survival"), placements.recentServers(PLAYER, 2_000L + 30_001L));
    }

    @Test
    void eachPlayerKeepsABoundedNumberOfServers() {
        for (int index = 0; index < RecentPlacements.MAX_SERVERS_PER_PLAYER + 3; index++) {
            moved("server-" + index, 1_000L + index);
        }

        assertEquals(RecentPlacements.MAX_SERVERS_PER_PLAYER, placements.recentServers(PLAYER, 2_000L).size());
        assertEquals("server-" + (RecentPlacements.MAX_SERVERS_PER_PLAYER + 2), placements.recentServers(PLAYER, 2_000L).get(0));
    }

    private void moved(String server, long atMs) {
        Map<UUID, String> moved = new HashMap<>();
        moved.put(PLAYER, server);
        placements.changed(moved, Collections.<UUID>emptyList(), atMs);
    }
}
