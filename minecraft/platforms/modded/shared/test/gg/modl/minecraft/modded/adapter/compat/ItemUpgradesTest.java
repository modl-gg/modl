package gg.modl.minecraft.modded.adapter.compat;

import gg.modl.minecraft.modded.adapter.UsesStandInItemTags;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@UsesStandInItemTags
class ItemUpgradesTest {
    private static final int MINECRAFT_1_20_1_DATA_VERSION = 3465;
    private static final String NAME = "Kept";
    private static final int DAMAGE = 5;

    private static RegistryAccess registries;

    @BeforeAll
    static void bootstrap() {
        registries = TestRegistries.bootstrapped();
    }

    @Test
    void anItemSavedOnTheOldestSupportedVersionLoadsOnThisOne() throws IOException {
        ItemStack loaded = ItemCodec.decode(NbtText.write(savedOnMinecraft1201()), MINECRAFT_1_20_1_DATA_VERSION, registries);

        assertSame(Items.DIAMOND_SWORD, loaded.getItem());
        assertEquals(1, loaded.getCount());
        assertEquals(DAMAGE, loaded.getDamageValue());
        assertEquals(NAME, loaded.getHoverName().getString());
    }

    @Test
    void anUpgradedItemRoundTripsOnThisVersion() throws IOException {
        ItemStack upgraded = ItemCodec.decode(NbtText.write(savedOnMinecraft1201()), MINECRAFT_1_20_1_DATA_VERSION, registries);

        ItemStack reloaded = ItemCodec.decode(ItemCodec.encode(upgraded, registries), GameDataVersion.current(), registries);

        assertTrue(ItemStack.matches(upgraded, reloaded));
    }

    @Test
    void anItemSavedByThisVersionIsLeftAsItIs() throws IOException {
        CompoundTag saved = savedOnMinecraft1201();

        assertSame(saved, ItemUpgrades.toCurrent(saved, GameDataVersion.current()));
    }

    @Test
    void anItemSavedByANewerVersionIsRefused() {
        assertThrows(IOException.class, () -> ItemUpgrades.toCurrent(savedOnMinecraft1201(), GameDataVersion.current() + 1));
    }

    private static CompoundTag savedOnMinecraft1201() {
        CompoundTag display = new CompoundTag();
        display.putString("Name", "{\"text\":\"" + NAME + "\"}");
        CompoundTag tag = new CompoundTag();
        tag.putInt("Damage", DAMAGE);
        tag.put("display", display);
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:diamond_sword");
        item.putByte("Count", (byte) 1);
        item.put("tag", tag);
        return item;
    }
}
