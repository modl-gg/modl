package gg.modl.minecraft.modded.adapter.features;

import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryLocksTest {
    private static final UUID PLAYER = UUID.randomUUID();
    private static final Set<Action> GUARDED = EnumSet.of(Action.DROP_ITEM, Action.DROP_ALL_ITEMS, Action.SWAP_ITEM_WITH_OFFHAND);

    @Test
    void aLockedInventoryRefusesTheOffhandSwap() {
        assertFalse(new Locks(true, false).allowsAction(PLAYER, Action.SWAP_ITEM_WITH_OFFHAND));
    }

    @Test
    void anUnlockedInventoryAllowsTheOffhandSwap() {
        assertTrue(new Locks(false, true).allowsAction(PLAYER, Action.SWAP_ITEM_WITH_OFFHAND));
    }

    @Test
    void lockedDropsRefuseBothDrops() {
        Locks locks = new Locks(false, true);

        assertFalse(locks.allowsAction(PLAYER, Action.DROP_ITEM));
        assertFalse(locks.allowsAction(PLAYER, Action.DROP_ALL_ITEMS));
    }

    @Test
    void dropsFollowTheDropLockAlone() {
        Locks locks = new Locks(true, false);

        assertTrue(locks.allowsAction(PLAYER, Action.DROP_ITEM));
        assertTrue(locks.allowsAction(PLAYER, Action.DROP_ALL_ITEMS));
    }

    @Test
    void everyOtherActionPassesWhileEverythingIsLocked() {
        Locks locks = new Locks(true, true);

        for (Action action : EnumSet.complementOf(EnumSet.copyOf(GUARDED))) {
            assertTrue(locks.allowsAction(PLAYER, action), action.name());
        }
        assertTrue(locks.allowsAction(PLAYER, Action.START_DESTROY_BLOCK));
    }

    private record Locks(boolean inventory, boolean drops) implements InventoryLocks {
        @Override
        public boolean locksInventory(UUID uuid) {
            return inventory;
        }

        @Override
        public boolean locksDrops(UUID uuid) {
            return drops;
        }
    }
}
