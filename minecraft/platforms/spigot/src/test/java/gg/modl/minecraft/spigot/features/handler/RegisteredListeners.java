package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;

import static org.mockito.Mockito.mock;

final class RegisteredListeners {
    private RegisteredListeners() {
    }

    static void register(Listener listener, HandlerList handlers) {
        handlers.register(new RegisteredListener(listener, (owner, event) -> {
        }, EventPriority.HIGHEST, mock(JavaPlugin.class), false));
    }

    static boolean isRegistered(Listener listener, HandlerList handlers) {
        return Arrays.stream(handlers.getRegisteredListeners())
                .anyMatch(registered -> registered.getListener() == listener);
    }
}
