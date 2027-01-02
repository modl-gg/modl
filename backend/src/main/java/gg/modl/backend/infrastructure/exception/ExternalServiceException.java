package gg.modl.backend.infrastructure.exception;

import org.springframework.http.HttpStatus;

public class ExternalServiceException extends BaseApplicationException {
    public ExternalServiceException(String message, Throwable cause) {
        super(message, HttpStatus.BAD_GATEWAY, cause);
    }
}
