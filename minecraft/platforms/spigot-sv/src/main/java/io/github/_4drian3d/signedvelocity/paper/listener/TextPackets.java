package io.github._4drian3d.signedvelocity.paper.listener;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientChatCommand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientChatCommandUnsigned;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientChatMessage;
import io.github._4drian3d.signedvelocity.common.queue.SignedQueue;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import org.jspecify.annotations.Nullable;

final class TextPackets {
    private final SignedQueue chatQueue;
    private final SignedQueue commandQueue;

    TextPackets(final SignedQueue chatQueue, final SignedQueue commandQueue) {
        this.chatQueue = chatQueue;
        this.commandQueue = commandQueue;
    }

    @Nullable SignedQueue queueOf(final PacketTypeCommon type) {
        if (type == PacketType.Play.Client.CHAT_MESSAGE) {
            return chatQueue;
        }
        if (type == PacketType.Play.Client.CHAT_COMMAND || type == PacketType.Play.Client.CHAT_COMMAND_UNSIGNED) {
            return commandQueue;
        }
        return null;
    }

    static String keyOf(final PacketReceiveEvent event) {
        final PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Client.CHAT_MESSAGE) {
            return SignedConstants.verdictKey(new WrapperPlayClientChatMessage(event).getMessage());
        }
        if (type == PacketType.Play.Client.CHAT_COMMAND) {
            return SignedConstants.verdictKey(new WrapperPlayClientChatCommand(event).getCommand());
        }
        return SignedConstants.verdictKey(new WrapperPlayClientChatCommandUnsigned(event).getCommand());
    }
}
