package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import org.springframework.http.HttpStatus;

public class TemporaryUploadLimitExceededException extends BaseApplicationException {
    public static final String CODE = "UPLOAD_TEMPORARY_LIMIT";

    private static final String MESSAGE = "Too many files were uploaded recently. Try again in a few hours.";

    public TemporaryUploadLimitExceededException() {
        super(MESSAGE, HttpStatus.BAD_REQUEST, CODE);
    }

    @Override
    public String getMessage() {
        return MESSAGE;
    }
}
