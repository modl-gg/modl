package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

final class HandSwapGuard {
    private static final String SWAP_HANDS_EVENT = "org.bukkit.event.player.PlayerSwapHandItemsEvent";

    private final Class<? extends Event> eventType;
    private final Predicate<UUID> locksInventory;

    private HandSwapGuard(Class<? extends Event> eventType, Predicate<UUID> locksInventory) {
        this.eventType = eventType;
        this.locksInventory = locksInventory;
    }

    static Optional<HandSwapGuard> detect(Predicate<UUID> locksInventory) {
        try {
            return forEvent(Class.forName(SWAP_HANDS_EVENT).asSubclass(Event.class), locksInventory);
        } catch (ClassNotFoundException serverWithoutOffHand) {
            return Optional.empty();
        }
    }

    static Optional<HandSwapGuard> forEvent(Class<? extends Event> eventType, Predicate<UUID> locksInventory) {
        if (!PlayerEvent.class.isAssignableFrom(eventType) || !Cancellable.class.isAssignableFrom(eventType)) {
            return Optional.empty();
        }
        return Optional.of(new HandSwapGuard(eventType, locksInventory));
    }

    void registerWith(JavaPlugin plugin, Listener owner) {
        Bukkit.getPluginManager().registerEvent(eventType, owner, EventPriority.HIGH,
                (listener, event) -> cancelIfLocked(event), plugin, true);
    }

    void cancelIfLocked(Event event) {
        if (!eventType.isInstance(event)) return;
        if (locksInventory.test(((PlayerEvent) event).getPlayer().getUniqueId())) ((Cancellable) event).setCancelled(true);
    }
}
