package gg.modl.backend.infrastructure.overload;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.coyote.ActionCode;
import org.apache.coyote.Adapter;
import org.apache.coyote.Request;
import org.apache.coyote.Response;
import org.apache.tomcat.util.net.ApplicationBufferHandler;

final class UnreadBodies extends WrappedAdapter {
    static final int DRAINS = 16;
    private static final Duration DRAIN_TIME = Duration.ofSeconds(2);

    private final Semaphore drains = new Semaphore(DRAINS);

    UnreadBodies(Adapter server) {
        super(server);
    }

    @Override
    public void service(Request request, Response response) throws Exception {
        super.service(request, response);
        if (!isAsync(request) && !request.isFinished() && !drained(request)) {
            request.action(ActionCode.DISABLE_SWALLOW_INPUT, null);
        }
    }

    private static boolean isAsync(Request request) {
        AtomicBoolean async = new AtomicBoolean();
        request.action(ActionCode.ASYNC_IS_ASYNC, async);
        return async.get();
    }

    private boolean drained(Request request) {
        if (!drains.tryAcquire()) {
            return false;
        }
        try {
            return readToTheEnd(request);
        } catch (IOException gone) {
            return false;
        } finally {
            drains.release();
        }
    }

    private static boolean readToTheEnd(Request request) throws IOException {
        Discarded discarded = new Discarded();
        long deadline = System.nanoTime() + DRAIN_TIME.toNanos();
        while (System.nanoTime() - deadline < 0) {
            if (request.doRead(discarded) < 0) {
                return true;
            }
        }
        return false;
    }

    private static final class Discarded implements ApplicationBufferHandler {
        private ByteBuffer bytes = ByteBuffer.allocate(0);

        @Override
        public void setByteBuffer(ByteBuffer buffer) {
            bytes = buffer;
        }

        @Override
        public ByteBuffer getByteBuffer() {
            return bytes;
        }

        @Override
        public void expand(int size) {
        }
    }
}
