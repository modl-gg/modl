package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import org.springframework.http.HttpStatus;

public class VisitorStorageFullException extends BaseApplicationException {
    public static final String CODE = "UPLOAD_VISITOR_STORAGE_FULL";

    private static final String MESSAGE = "Files can't be attached right now because the space for them is full.";

    public VisitorStorageFullException() {
        super(MESSAGE, HttpStatus.INSUFFICIENT_STORAGE, CODE);
    }

    @Override
    public String getMessage() {
        return MESSAGE;
    }
}
