package gg.modl.backend.realtime.state;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class RealtimeFrameAssembler {
    private static final byte[] EMPTY = new byte[0];

    private byte[] buffer = EMPTY;
    private int length;

    public sealed interface Assembly permits Complete, Incomplete, TooLarge {
    }

    public record Complete(ByteBuffer payload) implements Assembly {
    }

    public record Incomplete() implements Assembly {
    }

    public record TooLarge() implements Assembly {
    }

    public Assembly append(ByteBuffer part, boolean last, int maxFrameBytes) {
        int size = part.remaining();
        if (size > maxFrameBytes - length) {
            reset();
            return new TooLarge();
        }
        if (last && length == 0) {
            return new Complete(part);
        }
        ensureCapacity(length + size, maxFrameBytes);
        part.get(buffer, length, size);
        length += size;
        if (!last) {
            return new Incomplete();
        }
        ByteBuffer payload = ByteBuffer.wrap(buffer, 0, length);
        reset();
        return new Complete(payload);
    }

    private void ensureCapacity(int required, int maxFrameBytes) {
        if (required <= buffer.length) {
            return;
        }
        int grown = Math.max(required, Math.min(maxFrameBytes, Math.max(buffer.length * 2, 4096)));
        buffer = Arrays.copyOf(buffer, grown);
    }

    private void reset() {
        buffer = EMPTY;
        length = 0;
    }
}
