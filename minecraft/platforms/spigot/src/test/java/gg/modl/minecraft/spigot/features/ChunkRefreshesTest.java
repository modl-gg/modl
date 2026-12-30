package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.replay.recording.ReplayRecorder;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChunkRefreshesTest {
    private static final int RADIUS = 1;
    private static final int VIEW = 3;
    private static final int SQUARE = 9;

    private final FeatureScheduler scheduler = mock(FeatureScheduler.class);
    private final ReplayRecorder recorder = mock(ReplayRecorder.class);
    private final SpigotTrackingRanges ranges = mock(SpigotTrackingRanges.class);
    private final ChunkRegions regions = mock(ChunkRegions.class);
    private final Map<World, List<Player>> online = new HashMap<>();
    private final Map<Long, List<Runnable>> tasks = new HashMap<>();
    private final List<String> refreshed = new ArrayList<>();
    private final Set<String> unloaded = new HashSet<>();
    private final Set<String> elsewhere = new HashSet<>();
    private final World world = world();
    private long tick;
    private int radius = RADIUS;
    private final ChunkRefreshes refreshes = new ChunkRefreshes(scheduler, recorder, ranges, regions, () -> radius,
            () -> tick * ChunkRefreshBudget.TICK_NANOS);

    @BeforeEach
    void tasksRunAtTheirTick() {
        doAnswer(call -> tasks.computeIfAbsent(tick + call.<Long>getArgument(2), ignored -> new ArrayList<>()).add(call.getArgument(1)))
                .when(scheduler).runForPlayerLater(any(UUID.class), any(Runnable.class), anyLong());
        when(ranges.sentChunks(any(Player.class))).thenReturn(VIEW);
        when(regions.ownsHere(any(World.class), anyInt(), anyInt()))
                .thenAnswer(call -> !elsewhere.contains(call.getArgument(1) + "," + call.getArgument(2)));
    }

    @Test
    void aRecordingGetsTheChunksWithinItsRadiusWithTheOwnChunkFirst() {
        refreshes.start(playerAt(world, 0, 0));
        assertTrue(refreshed.isEmpty());

        run(1);

        assertEquals("0,0", refreshed.get(0));
        assertEquals(SQUARE, refreshed.size());
        assertEquals(new HashSet<>(Arrays.asList("0,0", "1,0", "-1,0", "0,1", "0,-1", "1,1", "1,-1", "-1,1", "-1,-1")), new HashSet<>(refreshed));
    }

    @Test
    void recordingsThatStartTogetherShareOneRefreshOfAChunk() {
        for (int i = 0; i < 50; i++) refreshes.start(playerAt(world, 0, 0));

        run(200);

        assertEquals(SQUARE, refreshed.size());
        assertEquals(SQUARE, new HashSet<>(refreshed).size());
    }

    @Test
    void aChunkCostsTheServerEveryPlayerItIsSentTo() {
        for (int i = 0; i < 199; i++) playerAt(world, 1, 0);
        refreshes.start(playerAt(world, 0, 0));

        run(3);
        assertEquals(1, refreshed.size());

        run(1);
        assertEquals(2, refreshed.size());
        run(23);
        assertEquals(SQUARE, refreshed.size());
    }

    @Test
    void playersTooFarAwayToReceiveAChunkCostNothing() {
        for (int i = 0; i < 199; i++) playerAt(world, 40, 0);
        refreshes.start(playerAt(world, 0, 0));

        run(1);

        assertEquals(SQUARE, refreshed.size());
    }

    @Test
    void theNearestChunksOfEveryRecordingComeBeforeTheOuterChunksOfAny() {
        radius = 2;
        for (int i = 0; i < 10; i++) refreshes.start(playerAt(world, i * 20, 0));

        run(200);

        List<String> own = refreshed.subList(0, 10);
        for (int i = 0; i < 10; i++) assertTrue(own.contains(i * 20 + ",0"));
        List<String> surroundings = refreshed.subList(0, 10 * SQUARE);
        for (int i = 0; i < 10; i++) {
            assertTrue(surroundings.contains(i * 20 + ",0"));
            assertTrue(surroundings.contains((i * 20 + 1) + ",1"));
        }
        assertEquals(10 * 25, refreshed.size());
    }

    @Test
    void aCrowdRecordedTogetherGetsItsWholeRadiusOnce() {
        radius = 2;
        for (int i = 0; i < 50; i++) refreshes.start(playerAt(world, i % 2, 0));

        run(200);

        assertEquals(30, refreshed.size());
        assertEquals(30, new HashSet<>(refreshed).size());
    }

    @Test
    void aRecordingThatIsGoneHoldsNobodyBack() {
        radius = 2;
        Player gone = playerAt(world, 100, 0);
        UUID uuid = gone.getUniqueId();
        doNothing().when(scheduler).runForPlayerLater(eq(uuid), any(Runnable.class), anyLong());
        refreshes.start(gone);
        when(recorder.isRecording(uuid)).thenReturn(false);

        refreshes.start(playerAt(world, 0, 0));
        run(10);

        assertEquals(25, refreshed.size());
    }

    @Test
    void nothingIsRefreshedWhileTheRecorderIsBehind() {
        when(recorder.isBehind()).thenReturn(true);
        refreshes.start(playerAt(world, 0, 0));
        run(5);
        assertTrue(refreshed.isEmpty());

        when(recorder.isBehind()).thenReturn(false);
        run(1);
        assertEquals(SQUARE, refreshed.size());
    }

    @Test
    @SuppressWarnings("deprecation")
    void theRecorderExpectsEveryRefreshBeforeItIsSent() {
        Player player = playerAt(world, 0, 0);
        Player neighbour = playerAt(world, 1, 0);
        Player distant = playerAt(world, 40, 0);
        refreshes.start(player);
        run(1);

        InOrder order = inOrder(recorder, world);
        order.verify(recorder).expectRefresh(player.getUniqueId(), 0, 0);
        order.verify(recorder).expectRefresh(neighbour.getUniqueId(), 0, 0);
        order.verify(world).refreshChunk(0, 0);
        verify(recorder, never()).expectRefresh(eq(distant.getUniqueId()), anyInt(), anyInt());
    }

    @Test
    void aChunkOfAnotherRegionWaitsUntilItIsOwned() {
        elsewhere.add("1,0");
        refreshes.start(playerAt(world, 0, 0));
        run(1);
        assertEquals(SQUARE - 1, refreshed.size());

        elsewhere.clear();
        run((int) ChunkRefreshes.WATCH_TICKS);

        assertEquals(SQUARE, refreshed.size());
        assertEquals("1,0", refreshed.get(SQUARE - 1));
    }

    @Test
    @SuppressWarnings("deprecation")
    void aRefreshThatFailsHoldsNobodyBack() {
        World broken = world();
        doThrow(new IllegalStateException("another region")).when(broken).refreshChunk(anyInt(), anyInt());
        refreshes.start(playerAt(broken, 0, 0));
        assertThrows(IllegalStateException.class, () -> run(1));

        radius = 2;
        refreshes.start(playerAt(world, 0, 0));
        run(10);

        assertEquals(25, refreshed.size());
    }

    @Test
    void aRecordingThatStartsLaterGetsTheChunksAgain() {
        refreshes.start(playerAt(world, 0, 0));
        run(5);

        refreshes.start(playerAt(world, 0, 0));
        run(5);

        assertEquals(2 * SQUARE, refreshed.size());
        assertEquals(2, Collections.frequency(refreshed, "0,0"));
    }

    @Test
    void chunksTheClientHadBeyondTheRadiusFollowWhenThePlayerComesNear() {
        Player player = playerAt(world, 0, 0);
        refreshes.start(player);
        run(5);
        refreshed.clear();

        move(player, world, 2, 0);
        run((int) ChunkRefreshes.WATCH_TICKS);

        assertEquals(new HashSet<>(Arrays.asList("2,-1", "2,0", "2,1", "3,-1", "3,0", "3,1")), new HashSet<>(refreshed));
        assertEquals(6, refreshed.size());
    }

    @Test
    void chunksTheServerSendsAnywayAreNotRefreshed() {
        Player player = playerAt(world, 0, 0);
        refreshes.start(player);
        run(5);
        refreshed.clear();

        move(player, world, 20, 0);
        run((int) ChunkRefreshes.WATCH_TICKS);
        move(player, world, 2, 0);
        run((int) ChunkRefreshes.WATCH_TICKS);

        assertTrue(refreshed.isEmpty());
        assertTrue(tasks.isEmpty());
    }

    @Test
    void anUnloadedChunkIsLeftToTheServer() {
        unloaded.add("1,0");
        refreshes.start(playerAt(world, 0, 0));
        run(5);
        unloaded.clear();
        run((int) ChunkRefreshes.WATCH_TICKS);

        assertEquals(SQUARE - 1, refreshed.size());
    }

    @Test
    void anotherWorldEndsTheRefreshes() {
        Player player = playerAt(world, 0, 0);
        refreshes.start(player);

        move(player, world(), 0, 0);
        run(5);

        assertTrue(refreshed.isEmpty());
        assertTrue(tasks.isEmpty());
    }

    @Test
    void aRecordingThatEndedGetsNothingMore() {
        Player stopped = playerAt(world, 0, 0);
        Player gone = playerAt(world, 0, 0);
        refreshes.start(stopped);
        refreshes.start(gone);

        when(recorder.isRecording(stopped.getUniqueId())).thenReturn(false);
        refreshes.forget(gone.getUniqueId());
        run(5);

        assertTrue(refreshed.isEmpty());
        assertTrue(tasks.isEmpty());
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick++;
            List<Runnable> due = tasks.remove(tick);
            if (due != null) due.forEach(Runnable::run);
        }
    }

    private Player playerAt(World in, int chunkX, int chunkZ) {
        UUID uuid = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        move(player, in, chunkX, chunkZ);
        online.computeIfAbsent(in, ignored -> new ArrayList<>()).add(player);
        when(recorder.isRecording(uuid)).thenReturn(true);
        return player;
    }

    private static void move(Player player, World to, int chunkX, int chunkZ) {
        when(player.getWorld()).thenReturn(to);
        when(player.getLocation()).thenReturn(new Location(to, chunkX * 16 + 8, 64, chunkZ * 16 + 8));
    }

    @SuppressWarnings("deprecation")
    private World world() {
        World created = mock(World.class);
        when(created.getUID()).thenReturn(UUID.randomUUID());
        when(created.getPlayers()).thenAnswer(call -> online.getOrDefault(created, Collections.emptyList()));
        when(created.isChunkLoaded(anyInt(), anyInt())).thenAnswer(call -> !unloaded.contains(call.getArgument(0) + "," + call.getArgument(1)));
        when(created.refreshChunk(anyInt(), anyInt())).thenAnswer(call -> refreshed.add(call.getArgument(0) + "," + call.getArgument(1)));
        return created;
    }
}
