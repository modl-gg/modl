package gg.modl.backend.infrastructure.overload;

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.function.LongSupplier;

final class RequestBodyReader {
    static final Duration HEAD_START = Duration.ofSeconds(20);
    static final long SLOWEST_BYTES_PER_SECOND = 32L * 1024;

    private final LongSupplier nanoClock;

    RequestBodyReader(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    BufferedBody read(InputStream source, BodyLimit limit, MemoryLease memory) throws IOException {
        ByteChunks bytes = new ByteChunks();
        long spentReading = 0;
        boolean more = true;
        while (more) {
            makeRoom(bytes, memory);
            long askedAt = nanoClock.getAsLong();
            more = readMore(source, bytes, limit);
            spentReading += nanoClock.getAsLong() - askedAt;
            if (more && spentReading > allowedFor(bytes.size()).toNanos()) {
                throw RequestBodyRefusedException.tooSlow();
            }
        }
        return new BufferedBody(bytes, limit, memory);
    }

    static Duration allowedFor(long receivedBytes) {
        return HEAD_START.plusSeconds(receivedBytes / SLOWEST_BYTES_PER_SECOND);
    }

    private static void makeRoom(ByteChunks bytes, MemoryLease memory) throws RequestBodyRefusedException {
        int room = bytes.missingRoom();
        if (room == 0) {
            return;
        }
        if (!memory.reserve(room)) {
            throw RequestBodyRefusedException.overloaded();
        }
        bytes.addRoom(room);
    }

    private static boolean readMore(InputStream source, ByteChunks bytes, BodyLimit limit) throws IOException {
        int allowed = (int) Math.min(Integer.MAX_VALUE, limit.maxBytes() - bytes.size() + 1);
        int read = fill(source, bytes, allowed);
        if (bytes.size() > limit.maxBytes()) {
            throw RequestBodyRefusedException.tooLarge(limit);
        }
        return read >= 0;
    }

    private static int fill(InputStream source, ByteChunks bytes, int allowed) throws IOException {
        try {
            return bytes.fillFrom(source, allowed);
        } catch (IOException failed) {
            if (failed.getCause() instanceof SocketTimeoutException) {
                throw RequestBodyRefusedException.tooSlow();
            }
            throw failed;
        }
    }
}
