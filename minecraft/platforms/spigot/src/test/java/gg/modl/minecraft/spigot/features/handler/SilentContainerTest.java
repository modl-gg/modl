package gg.modl.minecraft.spigot.features.handler;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SilentContainerTest {

    @Test
    void smallContainersGetOneChestRow() {
        assertEquals(9, SilentContainer.chestSizeFor(0));
        assertEquals(9, SilentContainer.chestSizeFor(1));
        assertEquals(9, SilentContainer.chestSizeFor(3));
        assertEquals(9, SilentContainer.chestSizeFor(5));
        assertEquals(9, SilentContainer.chestSizeFor(9));
    }

    @Test
    void partialRowsRoundUpToAFullRow() {
        assertEquals(18, SilentContainer.chestSizeFor(10));
        assertEquals(27, SilentContainer.chestSizeFor(27));
        assertEquals(54, SilentContainer.chestSizeFor(54));
    }

    @Test
    void largerContainersClampToADoubleChest() {
        assertEquals(54, SilentContainer.chestSizeFor(55));
        assertEquals(54, SilentContainer.chestSizeFor(90));
    }
}
