package gg.modl.backend.storage;

import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import org.springframework.http.HttpStatus;

public class StaffUploadLimitExceededException extends BaseApplicationException {
    public static final String CODE = "UPLOAD_STAFF_LIMIT";

    private static final String MESSAGE = "You have too many unfinished uploads. Try again in an hour.";

    public StaffUploadLimitExceededException() {
        super(MESSAGE, HttpStatus.BAD_REQUEST, CODE);
    }

    @Override
    public String getMessage() {
        return MESSAGE;
    }
}
