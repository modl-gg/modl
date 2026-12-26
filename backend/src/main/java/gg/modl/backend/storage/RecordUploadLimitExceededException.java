package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import org.springframework.http.HttpStatus;

public class RecordUploadLimitExceededException extends BaseApplicationException {
    public static final String CODE = "UPLOAD_RECORD_LIMIT";

    private static final String MESSAGE = "This ticket or appeal cannot take more files.";

    public RecordUploadLimitExceededException() {
        super(MESSAGE, HttpStatus.BAD_REQUEST, CODE);
    }

    @Override
    public String getMessage() {
        return MESSAGE;
    }
}
