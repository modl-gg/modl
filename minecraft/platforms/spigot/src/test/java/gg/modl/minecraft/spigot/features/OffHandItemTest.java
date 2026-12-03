package gg.modl.minecraft.spigot.features;

import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OffHandItemTest {

    @Test
    void theOffHandItemIsReadWhenTheServerHasAnOffHand() {
        OffHandEquipment equipment = mock(OffHandEquipment.class);
        ItemStack shield = mock(ItemStack.class);
        when(equipment.getItemInOffHand()).thenReturn(shield);

        assertSame(shield, OffHandItem.of(OffHandEquipment.class).read(equipment));
    }

    @Test
    void nothingIsReadWhenTheServerHasNoOffHand() {
        assertNull(OffHandItem.of(EntityEquipment.class).read(mock(EntityEquipment.class)));
    }

    @Test
    void anUnreadableOffHandIsSkipped() {
        OffHandEquipment equipment = mock(OffHandEquipment.class);
        when(equipment.getItemInOffHand()).thenThrow(new IllegalStateException("unloaded"));

        assertNull(OffHandItem.of(OffHandEquipment.class).read(equipment));
    }

    interface OffHandEquipment extends EntityEquipment {
        ItemStack getItemInOffHand();
    }
}
