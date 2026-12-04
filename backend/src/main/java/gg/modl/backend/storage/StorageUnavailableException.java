package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import java.time.Duration;

public class StorageUnavailableException extends ServiceUnavailableException {
    public static final String CODE = "STORAGE_UNAVAILABLE";

    public StorageUnavailableException(Duration retryAfter) {
        super("The file storage is not answering; try again shortly", CODE, retryAfter);
    }
}
