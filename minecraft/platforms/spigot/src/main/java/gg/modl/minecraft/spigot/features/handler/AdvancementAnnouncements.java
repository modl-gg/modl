package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

final class AdvancementAnnouncements {
    private static final String ADVANCEMENT_DONE_EVENT = "org.bukkit.event.player.PlayerAdvancementDoneEvent";
    private static final String COMPONENT = "net.kyori.adventure.text.Component";
    private static final String SET_MESSAGE = "message";

    private final Class<? extends Event> eventType;
    private final Method setMessage;
    private final Predicate<UUID> announces;

    private AdvancementAnnouncements(Class<? extends Event> eventType, Method setMessage, Predicate<UUID> announces) {
        this.eventType = eventType;
        this.setMessage = setMessage;
        this.announces = announces;
    }

    static Optional<AdvancementAnnouncements> detect(Predicate<UUID> announces, PluginLogger logger) {
        Class<? extends Event> eventType;
        try {
            eventType = Class.forName(ADVANCEMENT_DONE_EVENT).asSubclass(Event.class);
        } catch (ClassNotFoundException serverWithoutAdvancements) {
            return Optional.empty();
        }
        return forEvent(eventType, announces, logger);
    }

    static Optional<AdvancementAnnouncements> forEvent(Class<? extends Event> eventType, Predicate<UUID> announces,
                                                       PluginLogger logger) {
        if (!PlayerEvent.class.isAssignableFrom(eventType)) return Optional.empty();
        try {
            Class<?> component = Class.forName(COMPONENT, false, eventType.getClassLoader());
            return Optional.of(new AdvancementAnnouncements(eventType, eventType.getMethod(SET_MESSAGE, component),
                    announces));
        } catch (ReflectiveOperationException | LinkageError serverWithoutAnnouncementApi) {
            logger.debug("[staff-mode] This server cannot silence advancement announcements of staff: "
                    + serverWithoutAnnouncementApi);
            return Optional.empty();
        }
    }

    void registerWith(JavaPlugin plugin, Listener owner) {
        Bukkit.getPluginManager().registerEvent(eventType, owner, EventPriority.HIGHEST,
                (listener, event) -> silenceIfHidden(event), plugin);
    }

    void silenceIfHidden(Event event) throws EventException {
        if (!eventType.isInstance(event)) return;
        if (announces.test(((PlayerEvent) event).getPlayer().getUniqueId())) return;
        try {
            setMessage.invoke(event, (Object) null);
        } catch (ReflectiveOperationException failure) {
            throw new EventException(failure);
        }
    }
}
