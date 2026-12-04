package gg.modl.minecraft.spigot.features;

import org.bukkit.World;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpigotReplaysTest {
    @Test
    void mapsBukkitInventorySlotsToMenuSlots() {
        assertEquals(36, SpigotReplays.toProtocolSlot(0));
        assertEquals(44, SpigotReplays.toProtocolSlot(8));
        assertEquals(9, SpigotReplays.toProtocolSlot(9));
        assertEquals(35, SpigotReplays.toProtocolSlot(35));
        assertEquals(8, SpigotReplays.toProtocolSlot(36));
        assertEquals(5, SpigotReplays.toProtocolSlot(39));
        assertEquals(45, SpigotReplays.toProtocolSlot(40));
        assertEquals(-1, SpigotReplays.toProtocolSlot(41));
    }

    @Test
    void aLevelIsNamedByItsKeyAsJoinAndRespawnPacketsNameIt() {
        KeyedWorld world = mock(KeyedWorld.class);
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(world.getName()).thenReturn("lobby");
        when(world.getKey()).thenReturn("minecraft:lobby");

        assertEquals("minecraft:lobby", SpigotReplays.levelName(world));
        assertEquals("minecraft:overworld", SpigotReplays.worldKey(world));
    }

    @Test
    void aServerWithoutLevelKeysNamesTheLevelByItsDimensionAsLegacyPacketsDo() {
        World overworld = mock(World.class);
        when(overworld.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(overworld.getName()).thenReturn("world");
        World nether = mock(World.class);
        when(nether.getEnvironment()).thenReturn(World.Environment.NETHER);
        when(nether.getName()).thenReturn("world_nether");

        assertEquals("minecraft:overworld", SpigotReplays.levelName(overworld));
        assertEquals("minecraft:the_nether", SpigotReplays.levelName(nether));
    }

    public abstract static class KeyedWorld implements World {
        public abstract Object getKey();
    }
}
