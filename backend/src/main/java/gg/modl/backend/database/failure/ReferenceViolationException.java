package gg.modl.backend.database.failure;

public class ReferenceViolationException extends RuntimeException {
    public ReferenceViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
