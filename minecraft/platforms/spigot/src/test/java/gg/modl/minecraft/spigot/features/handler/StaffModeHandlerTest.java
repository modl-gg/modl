package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StaffModeHandlerTest {
    private static final int HELD_SLOT = 3;

    private final UUID staffUuid = UUID.randomUUID();
    private final UUID clickedUuid = UUID.randomUUID();
    private final Player staff = mock(Player.class);
    private final Player clicked = mock(Player.class);
    private final StaffModeCore core = mock(StaffModeCore.class);
    private final StaffModeHandler handler = new StaffModeHandler(mock(JavaPlugin.class), mock(FeaturesLocaleManager.class),
            mock(PluginLogger.class), core, InteractionHand.of(HandedInteraction.class));

    @BeforeEach
    void enterStaffMode() {
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(inventory.getHeldItemSlot()).thenReturn(HELD_SLOT);
        when(staff.getUniqueId()).thenReturn(staffUuid);
        when(staff.getInventory()).thenReturn(inventory);
        when(clicked.getUniqueId()).thenReturn(clickedUuid);
        when(core.isInStaffMode(staffUuid)).thenReturn(true);
    }

    @Test
    void oneClickOnAPlayerSelectsThemOnceAlthoughTheClientSendsItForBothHands() {
        PlayerInteractEntityEvent mainHand = new HandedInteraction(staff, clicked, EquipmentSlot.HAND);
        PlayerInteractEntityEvent offHand = new HandedInteraction(staff, clicked, HandedInteraction.OTHER_HAND);

        handler.onEntityInteract(mainHand);
        handler.onEntityInteract(offHand);

        verify(core).handleTargetSelect(staffUuid, HELD_SLOT, clickedUuid);
        assertTrue(mainHand.isCancelled());
        assertTrue(offHand.isCancelled());
    }

    @Test
    void aClickOnAnEntityThatIsNoPlayerSelectsNothing() {
        PlayerInteractEntityEvent event = new HandedInteraction(staff, mock(Zombie.class), EquipmentSlot.HAND);

        handler.onEntityInteract(event);

        verify(core, never()).handleTargetSelect(any(UUID.class), anyInt(), any(UUID.class));
        assertTrue(event.isCancelled());
    }

    @Test
    void playersOutsideStaffModeInteractFreely() {
        when(core.isInStaffMode(staffUuid)).thenReturn(false);
        PlayerInteractEntityEvent event = new HandedInteraction(staff, clicked, EquipmentSlot.HAND);

        handler.onEntityInteract(event);

        verify(core, never()).handleTargetSelect(any(UUID.class), anyInt(), any(UUID.class));
        assertFalse(event.isCancelled());
    }
}
