package gg.modl.minecraft.spigot.features;

import org.bukkit.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ChunkRegionsTest {
    private final World world = mock(World.class);

    @Test
    void aServerWithoutRegionsOwnsEveryChunk() {
        assertTrue(ChunkRegions.of(Object.class).ownsHere(world, 3, 4));
    }

    @Test
    void aServerWithRegionsIsAskedForTheChunk() {
        ChunkRegions regions = ChunkRegions.of(RegionServer.class);

        assertTrue(regions.ownsHere(world, 3, 4));
        assertFalse(regions.ownsHere(world, 4, 3));
    }

    public static final class RegionServer {
        private RegionServer() {
        }

        public static boolean isOwnedByCurrentRegion(World world, int chunkX, int chunkZ) {
            return chunkX == 3 && chunkZ == 4;
        }
    }
}
