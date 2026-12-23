package gg.modl.backend.auth.signin;

import io.github.bucket4j.Bucket;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class AttemptReservation {
    private final List<Bucket> consumed;
    private final Runnable onSuccess;
    private final AtomicBoolean settled = new AtomicBoolean();

    AttemptReservation(List<Bucket> consumed, Runnable onSuccess) {
        this.consumed = List.copyOf(consumed);
        this.onSuccess = onSuccess;
    }

    public <T> Optional<T> check(Supplier<Optional<T>> attempt) {
        Optional<T> matched;
        try {
            matched = attempt.get();
        } catch (RuntimeException failure) {
            refund();
            throw failure;
        }
        matched.ifPresent(ignored -> succeeded());
        return matched;
    }

    public <T> T require(Supplier<Optional<T>> attempt, Supplier<? extends RuntimeException> mismatch) {
        return check(attempt).orElseThrow(mismatch);
    }

    public boolean passes(BooleanSupplier attempt) {
        return check(() -> attempt.getAsBoolean() ? Optional.of(Boolean.TRUE) : Optional.<Boolean>empty()).isPresent();
    }

    public void requirePass(BooleanSupplier attempt, Supplier<? extends RuntimeException> mismatch) {
        if (!passes(attempt)) {
            throw mismatch.get();
        }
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
