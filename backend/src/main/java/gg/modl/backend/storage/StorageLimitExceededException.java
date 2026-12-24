package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import java.util.OptionalLong;
import org.springframework.http.HttpStatus;

public class StorageLimitExceededException extends BaseApplicationException {
    public static final String CODE = "STORAGE_FULL";

    private final String reason;
    private final OptionalLong shortageBytes;

    public StorageLimitExceededException(String message) {
        this(message, OptionalLong.empty());
    }

    private StorageLimitExceededException(String message, OptionalLong shortageBytes) {
        super(message, HttpStatus.INSUFFICIENT_STORAGE, CODE);
        this.reason = message;
        this.shortageBytes = shortageBytes;
    }

    public static StorageLimitExceededException totalLimit(String message, long shortageBytes) {
        return new StorageLimitExceededException(message, OptionalLong.of(shortageBytes));
    }

    public OptionalLong shortageBytes() {
        return shortageBytes;
    }

    @Override
    public String getMessage() {
        return reason;
    }
}
