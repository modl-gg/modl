package gg.modl.backend.auth.signin;

import io.github.bucket4j.Bucket;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AttemptReservation {
    private final List<Bucket> consumed;
    private final Runnable onSuccess;
    private final AtomicBoolean settled = new AtomicBoolean();

    AttemptReservation(List<Bucket> consumed, Runnable onSuccess) {
        this.consumed = List.copyOf(consumed);
        this.onSuccess = onSuccess;
    }

    public void refund() {
        if (settled.compareAndSet(false, true)) {
            consumed.forEach(bucket -> bucket.addTokens(1));
        }
    }

    public void succeeded() {
        refund();
        onSuccess.run();
    }
}
