package io.github._4drian3d.signedvelocity.paper.listener;

import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.UUID;

public final class PlayerJoinListener implements EventListener<PlayerJoinEvent> {
    private final SignedQueue chatQueue;
    private final SignedQueue commandQueue;

    public PlayerJoinListener(final SignedQueue chatQueue, final SignedQueue commandQueue) {
        this.chatQueue = chatQueue;
        this.commandQueue = commandQueue;
    }

    @Override
    public EventPriority priority() {
        return EventPriority.LOWEST;
    }

    @Override
    public boolean ignoreCancelled() {
        return false;
    }

    @Override
    public void handle(final PlayerJoinEvent event) {
        open(event.getPlayer().getUniqueId());
    }

    void open(final UUID playerId) {
        this.chatQueue.open(playerId);
        this.commandQueue.open(playerId);
    }

    @Override
    public Class<PlayerJoinEvent> eventClass() {
        return PlayerJoinEvent.class;
    }
}
