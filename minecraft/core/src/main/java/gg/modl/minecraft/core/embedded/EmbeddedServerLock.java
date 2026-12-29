package gg.modl.minecraft.core.embedded;

import gg.modl.update.host.HostLocks;
import gg.modl.update.state.AttemptClock;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

final class EmbeddedServerLock implements AutoCloseable {
    static final long PREVIOUS_START_IDLE_MILLIS = TimeUnit.SECONDS.toMillis(AttemptClock.EMBEDDED_IDLE_SECONDS);

    private final HostLocks.Hold hold;
    private volatile boolean closed;

    private EmbeddedServerLock(HostLocks.Hold hold) {
        this.hold = hold;
    }

    static EmbeddedServerLock acquire(Path file, BooleanSupplier cancelled) {
        return acquire(file, cancelled, PREVIOUS_START_IDLE_MILLIS);
    }

    static EmbeddedServerLock acquire(Path file, BooleanSupplier cancelled, long previousStartIdleMillis) {
        try {
            return new EmbeddedServerLock(HostLocks.hold(file, previousStartIdleMillis, cancelled));
        } catch (HostLocks.HoldRefusedException refused) {
            if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
                throw new CancellationException("The built-in panel start was cancelled");
            }
            throw EmbeddedServerException.host("The built-in panel cannot start: " + refused.getMessage(), refused);
        } catch (FileSystemException notCreated) {
            throw EmbeddedServerException.acquisition("Could not create " + file + " (" + notCreated + "). Free disk space or fix"
                    + " the permissions of " + file.getParent() + "; modl tries again on the next start.", notCreated);
        } catch (IOException unsupported) {
            throw EmbeddedServerException.acquisition("Could not lock " + file + " (" + unsupported.getMessage()
                    + "). Keep the plugins/modl folder on a file system that supports file locks.", unsupported);
        }
    }

    void progress() {
        if (!closed) hold.progress();
    }

    @Override
    public void close() {
        closed = true;
        hold.close();
    }
}
