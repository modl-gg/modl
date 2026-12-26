package gg.modl.minecraft.spigot.features;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ArmorPointsTest {
    @Test
    void theArmorAttributeWinsUnderBothOfItsNames() {
        AttributePlayer older = mock(AttributePlayer.class);
        when(older.getAttribute(OlderAttribute.GENERIC_ARMOR)).thenReturn(() -> 17.6);
        NewerPlayer newer = mock(NewerPlayer.class);
        when(newer.getAttribute(NewerAttribute.ARMOR)).thenReturn(() -> 20.0);

        assertEquals(17, ArmorPoints.of(AttributePlayer.class, OlderAttribute.class).read(older));
        assertEquals(20, ArmorPoints.of(NewerPlayer.class, NewerAttribute.class).read(newer));
    }

    @Test
    void aServerWithoutAttributesCountsThePiecesWorn() {
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getArmorContents()).thenReturn(new ItemStack[]{new ItemStack(Material.LEATHER_BOOTS), null,
                new ItemStack(Material.DIAMOND_CHESTPLATE), new ItemStack(Material.GOLD_HELMET)});

        assertEquals(11, ArmorPoints.ofServer().read(player));
    }

    public interface AttributeValue {
        double getValue();
    }

    public enum OlderAttribute {
        GENERIC_ARMOR_TOUGHNESS, GENERIC_ARMOR
    }

    public interface NewerAttribute {
        NewerAttribute ARMOR = new NewerAttribute() {
        };
    }

    public interface AttributePlayer extends Player {
        AttributeValue getAttribute(OlderAttribute attribute);
    }

    public interface NewerPlayer extends Player {
        AttributeValue getAttribute(NewerAttribute attribute);
    }
}
