package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.adapter.GameBootstrap;
import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.minecraft.modded.adapter.compat.TestPlayers;
import gg.modl.minecraft.modded.adapter.mixin.ChunkMapAccess;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class TrackingTest {
    private static final int TRACKED_ID = 7;

    private final ServerLevel overworld = mock(ServerLevel.class);
    private final ServerLevel nether = mock(ServerLevel.class);
    private final List<ServerPlayer> refreshed = new ArrayList<>();
    private ServerPlayer tracked;

    @BeforeAll
    static void bootstrap() {
        GameBootstrap.run();
    }

    @BeforeEach
    void trackAPlayerInTheOverworld() throws ReflectiveOperationException {
        ServerChunkCache chunks = mock(ServerChunkCache.class);
        ChunkMap chunkMap = mock(ChunkMap.class, withSettings().extraInterfaces(ChunkMapAccess.class));
        TrackedEntityHandle handle = refreshed::add;
        Int2ObjectMap<?> tracking = Int2ObjectMaps.singleton(TRACKED_ID, handle);
        doReturn(tracking).when((ChunkMapAccess) chunkMap).modl$entityMap();
        Field field = ServerChunkCache.class.getField("chunkMap");
        field.setAccessible(true);
        field.set(chunks, chunkMap);
        when(overworld.getChunkSource()).thenReturn(chunks);
        tracked = playerIn(overworld);
        when(tracked.getId()).thenReturn(TRACKED_ID);
    }

    @Test
    void aViewerInTheSameLevelIsPairedAgain() {
        ServerPlayer viewer = playerIn(overworld);

        Tracking.refresh(tracked, viewer);

        assertEquals(List.of(viewer), refreshed);
    }

    @Test
    void aViewerInAnotherLevelIsLeftToTheGame() {
        Tracking.refresh(tracked, playerIn(nether));

        assertTrue(refreshed.isEmpty());
    }

    private static ServerPlayer playerIn(ServerLevel level) {
        ServerPlayer player = TestPlayers.withId(UUID.randomUUID());
        when(Ids.levelOf(player)).thenReturn(level);
        return player;
    }
}
