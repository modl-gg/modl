package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PublicMethods;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.lang.reflect.Method;
import java.util.Optional;

final class InteractionHand {
    private static final String ACCESSOR = "getHand";

    private final Optional<Method> accessor;

    private InteractionHand(Optional<Method> accessor) {
        this.accessor = accessor;
    }

    static InteractionHand of(Class<? extends PlayerInteractEntityEvent> eventType) {
        return new InteractionHand(PublicMethods.withoutParameters(eventType, ACCESSOR).stream()
                .filter(method -> method.getReturnType() == EquipmentSlot.class)
                .findFirst());
    }

    boolean isMain(PlayerInteractEntityEvent event) {
        if (!accessor.isPresent()) return true;
        try {
            return accessor.get().invoke(event) == EquipmentSlot.HAND;
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return true;
        }
    }
}
