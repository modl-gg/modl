package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.core.util.PublicMethods;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Optional;

final class OffHandItem {
    private static final String ACCESSOR = "getItemInOffHand";

    private final Optional<Method> accessor;

    private OffHandItem(Optional<Method> accessor) {
        this.accessor = accessor;
    }

    static OffHandItem of(Class<? extends EntityEquipment> equipmentType) {
        return new OffHandItem(PublicMethods.withoutParameters(equipmentType, ACCESSOR).stream()
                .filter(method -> ItemStack.class.isAssignableFrom(method.getReturnType()))
                .findFirst());
    }

    @Nullable ItemStack read(EntityEquipment equipment) {
        if (!accessor.isPresent()) return null;
        try {
            Object item = accessor.get().invoke(equipment);
            return item instanceof ItemStack ? (ItemStack) item : null;
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return null;
        }
    }
}
