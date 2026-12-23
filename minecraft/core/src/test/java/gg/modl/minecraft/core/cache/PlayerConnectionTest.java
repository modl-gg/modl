package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerConnectionTest {
    private final UUID player = UUID.randomUUID();

    @Test
    void theJoinAndTheQuitOfOnePlatformPlayerAreTheSameConnection() {
        Object platformPlayer = new Object();
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        registry.createProfile(player, PlayerConnection.of(platformPlayer));

        assertEquals(PlayerConnection.of(platformPlayer), PlayerConnection.of(platformPlayer));
        assertNotNull(registry.ownedProfile(player, PlayerConnection.of(platformPlayer)));
        registry.destroyProfile(player, PlayerConnection.of(platformPlayer));
        assertFalse(registry.hasProfile(player));
    }

    @Test
    void anotherPlatformPlayerIsAnotherConnectionEvenWhenItIsEqual() {
        String first = new String("Alex");
        String second = new String("Alex");
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        registry.createProfile(player, PlayerConnection.of(second));

        assertNotEquals(PlayerConnection.of(first), PlayerConnection.of(second));
        assertNull(registry.ownedProfile(player, PlayerConnection.of(first)));
        registry.destroyProfile(player, PlayerConnection.of(first));
        assertTrue(registry.hasProfile(player));
    }
}
