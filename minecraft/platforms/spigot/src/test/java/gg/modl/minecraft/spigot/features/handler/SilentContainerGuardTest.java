package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.text.ChatText;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class SilentContainerGuardTest {

    private final SilentContainerGuard guard = new SilentContainerGuard();

    @Test
    void shiftClickingItemsOutOfASilentContainerIsCancelled() {
        InventoryClickEvent click = click(viewOver(silentContainer()), InventoryType.SlotType.CONTAINER,
                InventoryAction.MOVE_TO_OTHER_INVENTORY);

        guard.onInventoryClick(click);

        assertTrue(click.isCancelled());
    }

    @Test
    void movingOwnItemsIntoASilentContainerIsCancelled() {
        InventoryClickEvent click = click(viewOver(silentContainer()), InventoryType.SlotType.QUICKBAR,
                InventoryAction.MOVE_TO_OTHER_INVENTORY);

        guard.onInventoryClick(click);

        assertTrue(click.isCancelled());
    }

    @Test
    void draggingAcrossASilentContainerIsCancelled() {
        InventoryDragEvent drag = drag(viewOver(silentContainer()));

        guard.onInventoryDrag(drag);

        assertTrue(drag.isCancelled());
    }

    @Test
    void otherInventoriesAreLeftAlone() {
        InventoryView chest = viewOver(mock(Inventory.class));
        InventoryClickEvent click = click(chest, InventoryType.SlotType.CONTAINER,
                InventoryAction.MOVE_TO_OTHER_INVENTORY);
        InventoryDragEvent drag = drag(chest);

        guard.onInventoryClick(click);
        guard.onInventoryDrag(drag);

        assertFalse(click.isCancelled());
        assertFalse(drag.isCancelled());
    }

    private static Inventory silentContainer() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), anyInt(), anyString()))
                    .thenAnswer(call -> inventoryHeldBy(call.getArgument(0)));
            return SilentContainer.create(27, ChatText.literal("Viewing: CHEST"));
        }
    }

    private static Inventory inventoryHeldBy(InventoryHolder holder) {
        Inventory inventory = mock(Inventory.class);
        when(inventory.getHolder()).thenReturn(holder);
        return inventory;
    }

    private static InventoryView viewOver(Inventory top) {
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(top);
        return view;
    }

    private static InventoryClickEvent click(InventoryView view, InventoryType.SlotType slotType,
                                             InventoryAction action) {
        return new InventoryClickEvent(view, slotType, 0, ClickType.SHIFT_LEFT, action);
    }

    private static InventoryDragEvent drag(InventoryView view) {
        return new InventoryDragEvent(view, null, new ItemStack(Material.DIAMOND), false,
                Collections.singletonMap(0, new ItemStack(Material.DIAMOND)));
    }
}
