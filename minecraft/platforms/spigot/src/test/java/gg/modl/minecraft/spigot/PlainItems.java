package gg.modl.minecraft.spigot;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.meta.ItemMeta;
import org.mockito.MockedStatic;

import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public final class PlainItems {
    private PlainItems() {
    }

    public static MockedStatic<Bukkit> comparable() {
        ItemFactory items = mock(ItemFactory.class);
        when(items.equals(nullable(ItemMeta.class), nullable(ItemMeta.class))).thenReturn(true);
        MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getItemFactory).thenReturn(items);
        return bukkit;
    }
}
