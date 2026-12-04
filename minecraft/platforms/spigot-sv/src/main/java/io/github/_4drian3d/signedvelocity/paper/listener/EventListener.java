package io.github._4drian3d.signedvelocity.paper.listener;

import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;
import io.github._4drian3d.signedvelocity.shared.logger.DebugLogger;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public interface EventListener<E extends Event> extends Listener, EventExecutor {
    EventPriority priority();

    boolean ignoreCancelled();

    void handle(final E event);

    Class<E> eventClass();

    @SuppressWarnings("unchecked")
    @Override
    default void execute(final Listener listener, final Event event) {
        this.handle((E) event);
    }

    static void registerAll(final JavaPlugin plugin, final SignedQueue chatQueue,
                            final SignedQueue commandQueue, final DebugLogger debugLogger) {
        final PluginManager pluginManager = plugin.getServer().getPluginManager();
        final PlayerJoinListener joinListener = new PlayerJoinListener(chatQueue, commandQueue);
        for (final Player online : plugin.getServer().getOnlinePlayers()) {
            joinListener.open(online.getUniqueId());
        }
        final EventListener<?>[] listeners = {
            joinListener,
            new DecorateChatListener(chatQueue),
            new PlayerChatListener(chatQueue, debugLogger),
            new PlayerCommandListener(commandQueue, debugLogger),
            new PlayerQuitListener(chatQueue, commandQueue)
        };
        for (final EventListener<?> listener : listeners) {
            pluginManager.registerEvent(
                listener.eventClass(),
                listener,
                listener.priority(),
                listener,
                plugin,
                listener.ignoreCancelled()
            );
        }
    }
}
