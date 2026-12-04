package io.github._4drian3d.signedvelocity.paper.listener;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;

import java.util.UUID;

public final class ReceivedTextListener extends PacketListenerAbstract {
    private final TextPackets packets;

    public ReceivedTextListener(final SignedQueue chatQueue, final SignedQueue commandQueue) {
        super(PacketListenerPriority.LOWEST);
        this.packets = new TextPackets(chatQueue, commandQueue);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        final SignedQueue queue = packets.queueOf(event.getPacketType());
        if (queue == null) {
            return;
        }
        final UUID sender = event.getUser().getUUID();
        if (sender != null) {
            queue.received(sender, TextPackets.keyOf(event));
        }
    }
}
