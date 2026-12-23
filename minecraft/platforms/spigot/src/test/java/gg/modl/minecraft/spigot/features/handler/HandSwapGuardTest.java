package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HandSwapGuardTest {
    private final UUID locked = UUID.randomUUID();
    private final UUID free = UUID.randomUUID();
    private final Set<UUID> lockedPlayers = Collections.singleton(locked);
    private final HandSwapGuard guard = HandSwapGuard.forEvent(SwapHands.class, lockedPlayers::contains)
            .orElseThrow(AssertionError::new);

    @Test
    void aPlayerWhoseInventoryIsLockedCannotSwapHands() {
        SwapHands event = new SwapHands(player(locked));

        guard.cancelIfLocked(event);

        assertTrue(event.isCancelled());
    }

    @Test
    void anyOtherPlayerSwapsHands() {
        SwapHands event = new SwapHands(player(free));

        guard.cancelIfLocked(event);

        assertFalse(event.isCancelled());
    }

    @Test
    void anEventThatCannotBeCancelledIsNotGuarded() {
        assertFalse(HandSwapGuard.forEvent(Uncancellable.class, uuid -> true).isPresent());
    }

    private static Player player(UUID uuid) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        return player;
    }

    public static final class SwapHands extends PlayerEvent implements Cancellable {
        private static final HandlerList HANDLERS = new HandlerList();

        private boolean cancelled;

        SwapHands(Player who) {
            super(who);
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public void setCancelled(boolean cancel) {
            cancelled = cancel;
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }

        public static HandlerList getHandlerList() {
            return HANDLERS;
        }
    }

    public static final class Uncancellable extends PlayerEvent {
        private static final HandlerList HANDLERS = new HandlerList();

        Uncancellable(Player who) {
            super(who);
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }

        public static HandlerList getHandlerList() {
            return HANDLERS;
        }
    }
}
