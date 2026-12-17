package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import org.jspecify.annotations.Nullable;

final class SentPacketBytes {
    private static final int MIN_SCRATCH_BYTES = 256;

    private SentPacketBytes() {
    }

    static byte @Nullable [] of(PacketSendEvent event, int maxBytes) {
        PacketWrapper<?> changed = event.needsReEncode() ? event.getLastUsedWrapper() : null;
        Object buffer = event.getByteBuf();
        return changed == null ? received(buffer, maxBytes) : reencoded(changed, expectedBytes(buffer, maxBytes), maxBytes);
    }

    private static byte @Nullable [] received(Object buffer, int maxBytes) {
        int length = ByteBufHelper.readableBytes(buffer);
        if (length <= 0 || length > maxBytes) return null;
        byte[] raw = new byte[length];
        ByteBufHelper.getBytes(buffer, ByteBufHelper.readerIndex(buffer), raw);
        return raw;
    }

    private static int expectedBytes(Object buffer, int maxBytes) {
        return Math.max(MIN_SCRATCH_BYTES, Math.min(maxBytes, ByteBufHelper.readableBytes(buffer)));
    }

    private static byte @Nullable [] reencoded(PacketWrapper<?> wrapper, int expectedBytes, int maxBytes) {
        Object original = wrapper.buffer;
        Object scratch = UnpooledByteBufAllocationHelper.buffer(expectedBytes);
        try {
            wrapper.buffer = scratch;
            wrapper.write();
            return received(scratch, maxBytes);
        } finally {
            wrapper.buffer = original;
            ByteBufHelper.release(scratch);
        }
    }
}
