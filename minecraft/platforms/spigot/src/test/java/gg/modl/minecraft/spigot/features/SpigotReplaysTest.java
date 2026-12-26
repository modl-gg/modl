package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.protocol.potion.PotionType;
import gg.modl.minecraft.replay.recording.RecordingSeed;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SpigotReplaysTest {
    @Test
    void aRecordingOpensWithTheWeatherOfTheWorld() {
        RecordingSeed seed = mock(RecordingSeed.class);

        SpigotReplays.seedWeather(seed, playerIn(true, true, null));

        verify(seed).weather(1f, 1f);
    }

    @Test
    void thunderWithoutAStormIsNotWeatherAPlayerSees() {
        RecordingSeed seed = mock(RecordingSeed.class);

        SpigotReplays.seedWeather(seed, playerIn(false, true, null));

        verify(seed).weather(0f, 0f);
    }

    @Test
    void aPersonalWeatherWinsOverTheWeatherOfTheWorld() {
        RecordingSeed seed = mock(RecordingSeed.class);

        SpigotReplays.seedWeather(seed, playerIn(true, true, WeatherType.CLEAR));
        verify(seed).weather(0f, 0f);

        SpigotReplays.seedWeather(seed, playerIn(false, false, WeatherType.DOWNFALL));
        verify(seed).weather(1f, 0f);
    }

    @Test
    void aRecordingOpensWithTheActiveEffects() {
        Player player = mock(Player.class);
        when(player.getEntityId()).thenReturn(7);
        when(player.getActivePotionEffects()).thenReturn(Arrays.asList(
                new PotionEffect(PotionEffectType.SPEED, 200, 1, true, false),
                new PotionEffect(PotionEffectType.JUMP, 100, 0)));
        PotionType speed = mock(PotionType.class);
        RecordingSeed seed = mock(RecordingSeed.class);

        SpigotReplays.seedEffects(seed, player, type -> type == PotionEffectType.SPEED ? speed : null);

        verify(seed).effect(7, speed, 1, 200, true, false);
        verifyNoMoreInteractions(seed);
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

    private static Player playerIn(boolean storm, boolean thundering, @Nullable WeatherType personal) {
        World world = mock(World.class);
        when(world.hasStorm()).thenReturn(storm);
        when(world.isThundering()).thenReturn(thundering);
        Player player = mock(Player.class);
        when(player.getWorld()).thenReturn(world);
        when(player.getPlayerWeather()).thenReturn(personal);
        return player;
    }

    public abstract static class KeyedWorld implements World {
        public abstract Object getKey();
    }
}
