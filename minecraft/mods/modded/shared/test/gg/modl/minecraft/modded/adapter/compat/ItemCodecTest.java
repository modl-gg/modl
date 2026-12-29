package gg.modl.minecraft.modded.adapter.compat;

import gg.modl.minecraft.modded.adapter.UsesStandInItemTags;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@UsesStandInItemTags
class ItemCodecTest {
    private static RegistryAccess registries;

    @BeforeAll
    static void bootstrap() {
        registries = TestRegistries.bootstrapped();
    }

    @Test
    void anItemThisServerDoesNotKnowIsRefused() throws IOException {
        CompoundTag saved = NbtText.read(ItemCodec.encode(new ItemStack(Items.DIAMOND_SWORD), registries));
        saved.putString("id", "removed_mod:staff_wand");

        assertThrows(Exception.class, () -> ItemCodec.decode(NbtText.write(saved), GameDataVersion.current(), registries));
    }

    @Test
    void aKnownItemComesBackAsItWas() throws IOException {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setDamageValue(3);

        ItemStack decoded = ItemCodec.decode(ItemCodec.encode(sword, registries), GameDataVersion.current(), registries);

        assertTrue(ItemStack.matches(sword, decoded));
    }
}
