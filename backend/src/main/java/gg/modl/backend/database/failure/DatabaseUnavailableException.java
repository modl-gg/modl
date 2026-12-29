package gg.modl.backend.database.failure;

import java.time.Duration;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public class DatabaseUnavailableException extends RuntimeException {
    public enum Reason {
        SHUTTING_DOWN("DATABASE_UNAVAILABLE", "The modl server is shutting down", false, null),
        LOCK_LOST("DATABASE_UNAVAILABLE", "The modl server lost its database and stopped serving", false, null),
        DISK_FULL("DATABASE_DISK_FULL", "The database cannot store more data because its disk is full", true, null),
        MOVING("DATABASE_MOVING", "modl is moving to another database; changes are paused until it restarts", true,
            Duration.ofSeconds(30));

        private final String code;
        private final String message;
        private final boolean readsStillWork;
        private final @Nullable Duration retryAfter;

        Reason(String code, String message, boolean readsStillWork, @Nullable Duration retryAfter) {
            this.code = code;
            this.message = message;
            this.readsStillWork = readsStillWork;
            this.retryAfter = retryAfter;
        }

        public String code() {
            return code;
        }

        public boolean readsStillWork() {
            return readsStillWork;
        }

        public Optional<Duration> retryAfter() {
            return Optional.ofNullable(retryAfter);
        }
    }

    private final Reason reason;

    public DatabaseUnavailableException(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    public DatabaseUnavailableException(Reason reason, Throwable cause) {
        super(reason.message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public String code() {
        return reason.code();
    }

    public String userMessage() {
        return reason.message;
    }
}
