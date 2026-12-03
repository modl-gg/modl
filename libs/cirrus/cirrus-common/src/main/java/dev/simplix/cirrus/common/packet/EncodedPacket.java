package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;

final class EncodedPacket {

    private final PacketTypeCommon type;
    private final ServerVersion serverVersion;
    private final User user;
    private final byte[] payload;

    private EncodedPacket(PacketTypeCommon type, ServerVersion serverVersion, User user, byte[] payload) {
        this.type = type;
        this.serverVersion = serverVersion;
        this.user = user;
        this.payload = payload;
    }

    static EncodedPacket copyOf(PacketSendEvent event) {
        PacketWrapper<?> changed = event.needsReEncode() ? event.getLastUsedWrapper() : null;
        byte[] payload = changed == null ? readable(event.getByteBuf()) : reencoded(changed);
        return new EncodedPacket(event.getPacketType(), event.getServerVersion(), event.getUser(), payload);
    }

    private static byte[] readable(Object buffer) {
        byte[] payload = new byte[ByteBufHelper.readableBytes(buffer)];
        ByteBufHelper.getBytes(buffer, ByteBufHelper.readerIndex(buffer), payload);
        return payload;
    }

    private static byte[] reencoded(PacketWrapper<?> wrapper) {
        Object original = wrapper.buffer;
        Object scratch = UnpooledByteBufAllocationHelper.buffer();
        try {
            wrapper.buffer = scratch;
            wrapper.write();
            return readable(scratch);
        } finally {
            wrapper.buffer = original;
            ByteBufHelper.release(scratch);
        }
    }

    PacketTypeCommon type() {
        return type;
    }

    boolean isAtLeast(ServerVersion version) {
        return serverVersion.isNewerThanOrEquals(version);
    }

    PacketWrapper<?> headerReader() {
        return PacketWrapper.createUniversalPacketWrapper(UnpooledByteBufAllocationHelper.wrappedBuffer(payload), serverVersion);
    }

    <T extends PacketWrapper<T>> T decodeInto(T wrapper) {
        wrapper.setServerVersion(serverVersion);
        wrapper.setClientVersion(user.getClientVersion());
        wrapper.setRegistryHolder(user);
        wrapper.setBuffer(UnpooledByteBufAllocationHelper.wrappedBuffer(payload));
        wrapper.read();
        return wrapper;
    }
}
