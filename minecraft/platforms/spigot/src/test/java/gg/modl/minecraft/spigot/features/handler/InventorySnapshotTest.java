package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.spigot.PlainItems;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;

class InventorySnapshotTest {
    private final MockedStatic<Bukkit> bukkit = PlainItems.comparable();
    private final ItemStack boots = new ItemStack(Material.IRON_BOOTS);
    private final ItemStack helmet = new ItemStack(Material.IRON_HELMET);
    private final ItemStack[] armor = {boots, null, null, helmet};

    @AfterEach
    void stopServer() {
        bukkit.close();
    }

    @Test
    void armorThatTheContentsLeaveOutFollowsThem() {
        ItemStack[] contents = new ItemStack[36];
        contents[0] = new ItemStack(Material.DIAMOND);

        ItemStack[] snapshot = InventorySnapshot.of(contents, armor);

        assertEquals(40, snapshot.length);
        assertEquals(contents[0], snapshot[0]);
        assertNotSame(contents[0], snapshot[0]);
        assertNull(snapshot[35]);
        assertEquals(boots, snapshot[36]);
        assertNull(snapshot[37]);
        assertEquals(helmet, snapshot[39]);
    }

    @Test
    void contentsThatHoldTheArmorStayAsTheyAre() {
        ItemStack[] contents = new ItemStack[41];
        contents[36] = boots;
        contents[39] = helmet;
        contents[40] = new ItemStack(Material.ARROW);

        assertArrayEquals(contents, InventorySnapshot.of(contents, armor));
    }
}
