package gg.modl.minecraft.core.cache;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerConnectionTest {
    private final UUID player = UUID.randomUUID();

    @Test
    void theJoinAndTheQuitOfOnePlatformPlayerAreTheSameConnection() {
        Object platformPlayer = new Object();
        CachedProfileRegistry registry = new CachedProfileRegistry();
        registry.createProfile(player, PlayerConnection.of(platformPlayer));

        assertEquals(PlayerConnection.of(platformPlayer), PlayerConnection.of(platformPlayer));
        assertFalse(registry.isSuperseded(player, PlayerConnection.of(platformPlayer)));
        registry.destroyProfile(player, PlayerConnection.of(platformPlayer));
        assertFalse(registry.hasProfile(player));
    }

    @Test
    void anotherPlatformPlayerIsAnotherConnectionEvenWhenItIsEqual() {
        String first = new String("Alex");
        String second = new String("Alex");
        CachedProfileRegistry registry = new CachedProfileRegistry();
        registry.createProfile(player, PlayerConnection.of(second));

        assertNotEquals(PlayerConnection.of(first), PlayerConnection.of(second));
        assertTrue(registry.isSuperseded(player, PlayerConnection.of(first)));
        registry.destroyProfile(player, PlayerConnection.of(first));
        assertTrue(registry.hasProfile(player));
    }
}
