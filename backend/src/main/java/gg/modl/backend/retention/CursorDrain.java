package gg.modl.backend.retention;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

public final class CursorDrain<K> {
    private final TimedDrain drain;
    private final AtomicReference<Optional<K>> position = new AtomicReference<>(Optional.empty());

    CursorDrain(TimedDrain drain) {
        this.drain = drain;
    }

    public long run(CursorStep<K> step) {
        CursorRun<K> run = drain.follow(position.getAndSet(Optional.empty()), step);
        position.set(run.stoppedAt());
        return run.deleted();
    }
}
