package gg.modl.backend.infrastructure.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends BaseApplicationException {
    public ForbiddenException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public ForbiddenException(String message, String machineCode) {
        super(message, HttpStatus.FORBIDDEN, machineCode);
    }
}
