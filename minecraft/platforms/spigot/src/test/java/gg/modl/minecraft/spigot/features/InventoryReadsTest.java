package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.protocol.item.ItemStack;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.spigot.PlainItems;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InventoryReadsTest {
    private static final UUID PLAYER = UUID.randomUUID();

    private final FeatureScheduler scheduler = mock(FeatureScheduler.class);
    private final List<Runnable> nextTick = new ArrayList<>();
    private final Set<UUID> recorded = new HashSet<>(Arrays.asList(PLAYER));
    private final List<Map<Integer, ItemStack>> reads = new ArrayList<>();
    private final List<Material> converted = new ArrayList<>();
    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final org.bukkit.inventory.ItemStack[] contents = new org.bukkit.inventory.ItemStack[36];
    private final InventoryReads inventories = new InventoryReads(scheduler, recorded::contains, item -> {
        converted.add(item.getType());
        return mock(ItemStack.class);
    }, (uuid, slots) -> reads.add(slots));

    @BeforeEach
    void playerHasAnInventory() {
        when(player.getUniqueId()).thenReturn(PLAYER);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getContents()).thenReturn(contents);
        when(inventory.getArmorContents()).thenReturn(new org.bukkit.inventory.ItemStack[4]);
        doAnswer(call -> nextTick.add(call.getArgument(1))).when(scheduler).runForPlayerLater(eq(PLAYER), any(Runnable.class), eq(1L));
    }

    @Test
    void severalChangesInOneTickCauseOneRead() {
        contents[0] = new org.bukkit.inventory.ItemStack(Material.DIAMOND_SWORD);

        inventories.onClick(click());
        inventories.onClick(click());
        PlayerDropItemEvent drop = mock(PlayerDropItemEvent.class);
        when(drop.getPlayer()).thenReturn(player);
        inventories.onDrop(drop);
        assertTrue(reads.isEmpty());
        tick();

        assertEquals(1, reads.size());
        assertEquals(new HashSet<>(Arrays.asList(36)), reads.get(0).keySet());
    }

    @Test
    void theNextChangeIsReadAgain() {
        inventories.onClick(click());
        tick();
        InventoryCloseEvent close = mock(InventoryCloseEvent.class);
        when(close.getPlayer()).thenReturn(player);

        inventories.onClose(close);
        tick();

        assertEquals(2, reads.size());
    }

    @Test
    void aPlayerWhoIsNotRecordedIsNeverRead() {
        recorded.clear();

        inventories.onClick(click());

        assertTrue(nextTick.isEmpty());
    }

    @Test
    void aRecordingThatEndedBeforeTheReadGetsNothing() {
        inventories.onClick(click());
        recorded.clear();
        tick();

        assertTrue(reads.isEmpty());
    }

    @Test
    void aPlayerWhoQuitBeforeTheReadIsNotRead() {
        inventories.onClick(click());
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        inventories.onQuit(quit);
        tick();

        assertTrue(reads.isEmpty());
    }

    @Test
    void onlyChangedItemsAreConvertedAgain() {
        contents[0] = new org.bukkit.inventory.ItemStack(Material.DIAMOND_SWORD);
        contents[9] = new org.bukkit.inventory.ItemStack(Material.DIRT, 4);
        Map<Integer, ItemStack> seeded = inventories.menuSlots(PLAYER, inventory);
        converted.clear();

        contents[9].setAmount(3);
        inventories.onClick(click());
        try (MockedStatic<Bukkit> comparable = PlainItems.comparable()) {
            tick();
        }

        assertEquals(Arrays.asList(Material.DIRT), converted);
        assertSame(seeded.get(36), reads.get(0).get(36));
    }

    @Test
    void wornArmorIsReadIntoItsMenuSlots() {
        org.bukkit.inventory.ItemStack[] armor = new org.bukkit.inventory.ItemStack[4];
        armor[0] = new org.bukkit.inventory.ItemStack(Material.IRON_BOOTS);
        armor[3] = new org.bukkit.inventory.ItemStack(Material.IRON_HELMET);
        when(inventory.getArmorContents()).thenReturn(armor);

        assertEquals(new HashSet<>(Arrays.asList(5, 8)), inventories.menuSlots(PLAYER, inventory).keySet());
    }

    @Test
    void mapsBukkitInventorySlotsToMenuSlots() {
        assertEquals(36, InventoryReads.toMenuSlot(0));
        assertEquals(44, InventoryReads.toMenuSlot(8));
        assertEquals(9, InventoryReads.toMenuSlot(9));
        assertEquals(35, InventoryReads.toMenuSlot(35));
        assertEquals(8, InventoryReads.toMenuSlot(36));
        assertEquals(5, InventoryReads.toMenuSlot(39));
        assertEquals(45, InventoryReads.toMenuSlot(40));
        assertEquals(-1, InventoryReads.toMenuSlot(41));
    }

    private InventoryClickEvent click() {
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getWhoClicked()).thenReturn(player);
        return event;
    }

    private void tick() {
        List<Runnable> due = new ArrayList<>(nextTick);
        nextTick.clear();
        due.forEach(Runnable::run);
    }
}
