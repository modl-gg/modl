package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.spigot.features.UnrecordedChunks.Position;
import gg.modl.replay.recording.ReplayRecorder;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

final class ChunkRefreshes {
    static final int CHUNKS_PER_TICK = 9;
    static final int SERVER_SENDS_PER_TICK = 64;
    static final int LEAST_SENDS_PER_CHUNK = 4;
    static final long WATCH_TICKS = 20L;
    private static final long NEXT_TICK = 1L;
    private static final int OUTER_RING = 2;

    private final FeatureScheduler scheduler;
    private final ReplayRecorder recorder;
    private final SpigotTrackingRanges ranges;
    private final ChunkRegions regions;
    private final IntSupplier radiusChunks;
    private final ChunkRefreshBudget budget;
    private final Map<UUID, UnrecordedChunks> unrecorded = new ConcurrentHashMap<>();

    ChunkRefreshes(FeatureScheduler scheduler, ReplayRecorder recorder, SpigotTrackingRanges ranges, ChunkRegions regions,
                   IntSupplier radiusChunks, LongSupplier nanoClock) {
        this.scheduler = scheduler;
        this.recorder = recorder;
        this.ranges = ranges;
        this.regions = regions;
        this.radiusChunks = radiusChunks;
        this.budget = new ChunkRefreshBudget(SERVER_SENDS_PER_TICK, nanoClock);
    }

    void start(Player player) {
        UnrecordedChunks chunks = new UnrecordedChunks(player.getWorld(), Position.of(player), ranges.sentChunks(player));
        unrecorded.put(player.getUniqueId(), chunks);
        refreshLater(player, chunks, NEXT_TICK);
    }

    void forget(UUID uuid) {
        unrecorded.remove(uuid);
    }

    void clear() {
        unrecorded.clear();
    }

    private void refreshLater(Player player, UnrecordedChunks chunks, long ticks) {
        scheduler.runForPlayerLater(player.getUniqueId(), () -> refresh(player, chunks), ticks);
    }

    private void refresh(Player player, UnrecordedChunks chunks) {
        UUID uuid = player.getUniqueId();
        if (unrecorded.get(uuid) != chunks) return;
        if (!recorder.isRecording(uuid) || !chunks.in(player.getWorld())) {
            unrecorded.remove(uuid, chunks);
            return;
        }
        try {
            boolean served = refreshAround(player, chunks);
            if (chunks.isEmpty()) unrecorded.remove(uuid, chunks);
            else refreshLater(player, chunks, served ? WATCH_TICKS : NEXT_TICK);
        } catch (RuntimeException e) {
            unrecorded.remove(uuid, chunks);
            throw e;
        }
    }

    private boolean refreshAround(Player player, UnrecordedChunks chunks) {
        Position center = Position.of(player);
        int radius = radiusChunks.getAsInt();
        if (chunks.servedAround(center, radius)) return true;
        int turn = lowestRingOfOthers(chunks);
        if (chunks.nextRing() > turn || !sending()) return false;
        World world = player.getWorld();
        int view = ranges.sentChunks(player);
        chunks.dropBeyond(center, view);
        List<Player> receivers = world.getPlayers();
        boolean complete = true;
        int refreshed = 0;
        for (Position chunk : chunks.around(center, radius)) {
            chunks.reachRing(Math.min(OUTER_RING, chunk.distance(center)));
            if (chunks.nextRing() > turn) return false;
            if (!regions.ownsHere(world, chunk.getX(), chunk.getZ())) {
                complete = false;
                continue;
            }
            if (!world.isChunkLoaded(chunk.getX(), chunk.getZ())) {
                chunks.remove(chunk);
                continue;
            }
            if (refreshed == CHUNKS_PER_TICK || !sending()) return false;
            refresh(world, chunk, receivers, view);
            refreshed++;
        }
        chunks.reachRing(OUTER_RING);
        if (complete) chunks.markServed(center, radius);
        return true;
    }

    private boolean sending() {
        return !recorder.isBehind() && budget.open();
    }

    private int lowestRingOfOthers(UnrecordedChunks own) {
        int lowest = OUTER_RING;
        for (Map.Entry<UUID, UnrecordedChunks> entry : unrecorded.entrySet()) {
            UnrecordedChunks chunks = entry.getValue();
            if (chunks != own && recorder.isRecording(entry.getKey())) lowest = Math.min(lowest, chunks.nextRing());
        }
        return lowest;
    }

    @SuppressWarnings("deprecation")
    private void refresh(World world, Position chunk, List<Player> receivers, int view) {
        int sends = 0;
        for (Player receiver : receivers) {
            if (chunk.distance(Position.of(receiver)) > view) continue;
            sends++;
            recorder.expectRefresh(receiver.getUniqueId(), chunk.getX(), chunk.getZ());
        }
        for (UnrecordedChunks chunks : unrecorded.values()) {
            if (chunks.in(world)) chunks.remove(chunk);
        }
        budget.spend(Math.max(LEAST_SENDS_PER_CHUNK, sends));
        world.refreshChunk(chunk.getX(), chunk.getZ());
    }
}
