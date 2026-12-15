package gg.modl.minecraft.spigot.features.handler.belongings;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NativeItemsTest {
    private static final ItemStack CRAFT_MIRROR = new ItemStack(Material.STONE, 1);
    private static final ItemStack BUKKIT_MIRROR = new ItemStack(Material.DIRT, 2);

    @Test
    void serversBefore264MirrorThroughAsCraftMirror() throws NoSuchMethodException {
        NativeItems items = NativeItems.of(CraftItemStackBefore264.class);

        assertEquals(NativeStack.class, items.stackType());
        assertSame(CRAFT_MIRROR, items.mirror(new NativeStack()));
    }

    @Test
    void minecraft264ServersMirrorThroughAsBukkitMirror() throws NoSuchMethodException {
        NativeItems items = NativeItems.of(CraftItemStack264.class);

        assertSame(BUKKIT_MIRROR, items.mirror(new NativeStack()));
    }

    @Test
    void aServerWithoutAnyMirrorIsRefusedAtDetection() {
        assertThrows(NoSuchMethodException.class, () -> NativeItems.of(CraftItemStackWithoutMirror.class));
    }

    public static final class NativeStack {
        public static boolean matches(NativeStack left, NativeStack right) {
            return left == right;
        }
    }

    public static final class CraftItemStackBefore264 {
        public static NativeStack asNMSCopy(ItemStack item) {
            return new NativeStack();
        }

        public static ItemStack asCraftMirror(NativeStack stack) {
            return CRAFT_MIRROR;
        }
    }

    public static final class CraftItemStack264 {
        public static NativeStack asNMSCopy(ItemStack item) {
            return new NativeStack();
        }

        public static ItemStack asBukkitMirror(NativeStack stack) {
            return BUKKIT_MIRROR;
        }

        public static ItemStack asBukkitCopy(NativeStack stack) {
            return CRAFT_MIRROR;
        }
    }

    public static final class CraftItemStackWithoutMirror {
        public static NativeStack asNMSCopy(ItemStack item) {
            return new NativeStack();
        }
    }
}
