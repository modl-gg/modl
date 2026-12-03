package io.github._4drian3d.signedvelocity.paper.listener;

import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.User;
import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;
import io.github._4drian3d.signedvelocity.common.queue.SignedResult;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TextPacketListenersTest {
    private static final UUID PLAYER = UUID.fromString("1bade2a0-c703-3923-95c2-55c2a99049fd");
    private static final String MUTED = SignedConstants.verdictKey("/msg friend hi");
    private static final String HOME = SignedConstants.verdictKey("/home");

    private final SignedQueue chatQueue = new SignedQueue();
    private final SignedQueue commandQueue = new SignedQueue();
    private final CancelledTextListener cancelled = new CancelledTextListener(chatQueue, commandQueue);

    @BeforeEach
    void join() {
        chatQueue.open(PLAYER);
        commandQueue.open(PLAYER);
    }

    @AfterEach
    void close() {
        chatQueue.close();
        commandQueue.close();
    }

    @Test
    void packetsAreRecordedFirstAndWithdrawnLast() {
        assertEquals(PacketListenerPriority.LOWEST, new ReceivedTextListener(chatQueue, commandQueue).getPriority());
        assertEquals(PacketListenerPriority.MONITOR, cancelled.getPriority());
    }

    @Test
    void aCommandPacketCancelledByAnotherListenerLeavesNoKeyBehind() {
        commandQueue.deliver(PLAYER, SignedResult.cancel().forKey(MUTED));
        commandQueue.received(PLAYER, MUTED);
        cancelled.onPacketReceive(packet(PacketType.Play.Client.CHAT_COMMAND_UNSIGNED, true));
        commandQueue.deliver(PLAYER, SignedResult.allowed().forKey(HOME));
        commandQueue.received(PLAYER, HOME);

        assertFalse(rewrittenCommandCancelled("/essentials:home"));
    }

    @Test
    void aCommandPacketThatWentThroughKeepsItsKey() {
        commandQueue.deliver(PLAYER, SignedResult.cancel().forKey(MUTED));
        commandQueue.received(PLAYER, MUTED);
        cancelled.onPacketReceive(packet(PacketType.Play.Client.CHAT_COMMAND_UNSIGNED, false));

        assertTrue(rewrittenCommandCancelled("/essentials:msg friend hi"));
    }

    @Test
    void aCancelledChatPacketWithdrawsOnlyFromTheChatQueue() {
        commandQueue.deliver(PLAYER, SignedResult.cancel().forKey(MUTED));
        commandQueue.received(PLAYER, MUTED);
        cancelled.onPacketReceive(packet(PacketType.Play.Client.CHAT_MESSAGE, true));

        assertTrue(rewrittenCommandCancelled("/essentials:msg friend hi"));
    }

    private boolean rewrittenCommandCancelled(String eventText) {
        return commandQueue.dataFrom(PLAYER).nextEventResult(SignedConstants.verdictKey(eventText)).join().cancelled();
    }

    private static PacketReceiveEvent packet(PacketTypeCommon type, boolean cancelled) {
        User user = mock(User.class);
        when(user.getUUID()).thenReturn(PLAYER);
        PacketReceiveEvent event = mock(PacketReceiveEvent.class);
        when(event.getPacketType()).thenReturn(type);
        when(event.isCancelled()).thenReturn(cancelled);
        when(event.getUser()).thenReturn(user);
        return event;
    }
}
