package io.github._4drian3d.signedvelocity.paper;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import io.github._4drian3d.signedvelocity.shared.logger.DebugLogger;
import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;
import io.github._4drian3d.signedvelocity.paper.listener.CancelledTextListener;
import io.github._4drian3d.signedvelocity.paper.listener.EventListener;
import io.github._4drian3d.signedvelocity.paper.listener.PluginMessagingListener;
import io.github._4drian3d.signedvelocity.paper.listener.ReceivedTextListener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class SignedVelocity implements AutoCloseable {
    private final SignedQueue chatQueue = new SignedQueue();
    private final SignedQueue commandQueue = new SignedQueue();
    private final List<PacketListenerCommon> packetListeners = new ArrayList<>();

    private SignedVelocity() {}

    public static SignedVelocity start(JavaPlugin plugin) {
        SignedVelocity signedVelocity = new SignedVelocity();
        try {
            signedVelocity.register(plugin, new DebugLogger.Slf4j(plugin.getSLF4JLogger()));
        } catch (RuntimeException | LinkageError failure) {
            signedVelocity.close();
            throw failure;
        }
        return signedVelocity;
    }

    private void register(JavaPlugin plugin, DebugLogger debugLogger) {
        EventManager packets = PacketEvents.getAPI().getEventManager();
        packetListeners.add(packets.registerListener(new ReceivedTextListener(chatQueue, commandQueue)));
        packetListeners.add(packets.registerListener(new CancelledTextListener(chatQueue, commandQueue)));
        packetListeners.add(packets.registerListener(new PluginMessagingListener(chatQueue, commandQueue, debugLogger)));
        EventListener.registerAll(plugin, chatQueue, commandQueue, debugLogger);
    }

    @Override
    public void close() {
        if (!packetListeners.isEmpty()) {
            EventManager packets = PacketEvents.getAPI().getEventManager();
            for (PacketListenerCommon registered : packetListeners) {
                packets.unregisterListener(registered);
            }
            packetListeners.clear();
        }
        chatQueue.close();
        commandQueue.close();
    }
}
