package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.mockito.Mockito.mock;

final class RegisteredListeners {
    private RegisteredListeners() {
    }

    static void register(Listener listener, HandlerList handlers) {
        handlers.register(new RegisteredListener(listener, (owner, event) -> {
        }, EventPriority.HIGHEST, mock(JavaPlugin.class), false));
    }

    static void registerHandlers(Listener listener) {
        for (Method method : listener.getClass().getDeclaredMethods()) {
            EventHandler handler = method.getAnnotation(EventHandler.class);
            if (handler == null) continue;
            Class<?> eventType = method.getParameterTypes()[0];
            handlersOf(eventType).register(new RegisteredListener(listener, (owner, event) -> {
                if (eventType.isInstance(event)) invoke(method, owner, event);
            }, handler.priority(), mock(JavaPlugin.class), handler.ignoreCancelled()));
        }
    }

    static void dispatch(Event event) {
        for (RegisteredListener registered : event.getHandlers().getRegisteredListeners()) {
            try {
                registered.callEvent(event);
            } catch (EventException failure) {
                throw new AssertionError(failure);
            }
        }
    }

    private static HandlerList handlersOf(Class<?> eventType) {
        try {
            return (HandlerList) eventType.getMethod("getHandlerList").invoke(null);
        } catch (ReflectiveOperationException failure) {
            throw new LinkageError(failure.getMessage(), failure);
        }
    }

    private static void invoke(Method handler, Listener listener, Event event) {
        try {
            handler.invoke(listener, event);
        } catch (ReflectiveOperationException failure) {
            throw new LinkageError(failure.getMessage(), failure);
        }
    }

    static boolean isRegistered(Listener listener, HandlerList handlers) {
        return Arrays.stream(handlers.getRegisteredListeners())
                .anyMatch(registered -> registered.getListener() == listener);
    }
}
