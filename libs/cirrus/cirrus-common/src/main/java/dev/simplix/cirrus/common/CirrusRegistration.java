package dev.simplix.cirrus.common;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class CirrusRegistration implements AutoCloseable {

    private final Deque<Runnable> undoSteps = new ArrayDeque<>();
    private boolean closed;

    public synchronized void onClose(Runnable undo) {
        if (closed) {
            throw new IllegalStateException("The menu library registration is already closed");
        }
        undoSteps.push(undo);
    }

    public <T> void registerService(Class<T> serviceClass, T implementation) {
        CirrusServiceRegistry.register(serviceClass, implementation);
        onClose(() -> CirrusServiceRegistry.unregister(serviceClass, implementation));
    }

    public void registerPacketListener(PacketListenerCommon listener) {
        EventManager eventManager = PacketEvents.getAPI().getEventManager();
        PacketListenerCommon registered = eventManager.registerListener(listener);
        onClose(() -> eventManager.unregisterListener(registered));
    }

    @Override
    public void close() {
        List<Runnable> steps;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            steps = new ArrayList<>(undoSteps);
            undoSteps.clear();
        }
        for (Runnable step : steps) {
            try {
                step.run();
            } catch (RuntimeException e) {
                log.warn("Could not undo a menu library registration", e);
            }
        }
    }
}
