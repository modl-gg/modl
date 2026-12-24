package gg.modl.minecraft.core.session;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class OncePerSessionNotice {
    private final BiConsumer<UUID, Runnable> playerThread;
    private final Consumer<UUID> message;
    private final Set<UUID> present = ConcurrentHashMap.newKeySet();
    private final Set<UUID> noticed = ConcurrentHashMap.newKeySet();
    private final Set<UUID> dispatching = ConcurrentHashMap.newKeySet();
    private volatile boolean active;

    public OncePerSessionNotice(BiConsumer<UUID, Runnable> playerThread, Consumer<UUID> message) {
        this.playerThread = playerThread;
        this.message = message;
    }

    public boolean active() {
        return active;
    }

    public boolean noticed(UUID player) {
        return noticed.contains(player);
    }

    public void setActive(boolean next) {
        boolean turnedOn = next && !active;
        active = next;
        if (!turnedOn) return;
        for (UUID player : present) notifyOnce(player);
    }

    public void arrived(UUID player) {
        present.add(player);
        if (active) notifyOnce(player);
    }

    public void departed(UUID player) {
        present.remove(player);
    }

    public void sessionEnded(UUID player) {
        present.remove(player);
        noticed.remove(player);
        dispatching.remove(player);
    }

    private void notifyOnce(UUID player) {
        if (noticed.contains(player) || !dispatching.add(player)) return;
        playerThread.accept(player, () -> {
            try {
                if (noticed.contains(player)) return;
                message.accept(player);
                if (dispatching.contains(player)) noticed.add(player);
            } finally {
                dispatching.remove(player);
            }
        });
    }
}
