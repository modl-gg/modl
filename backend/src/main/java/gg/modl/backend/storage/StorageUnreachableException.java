package gg.modl.backend.storage;

public class StorageUnreachableException extends RuntimeException {

    public StorageUnreachableException(String message, Throwable cause) {
        super(message, cause);
    }
}
