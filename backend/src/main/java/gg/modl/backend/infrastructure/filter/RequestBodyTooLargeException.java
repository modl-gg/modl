package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.infrastructure.exception.HttpErrorMapping;
import java.io.IOException;
import org.springframework.http.HttpStatus;

public final class RequestBodyTooLargeException extends IOException {
    public static final long MAX_BODY_BYTES = 16L * 1024 * 1024;
    public static final String CODE = HttpErrorMapping.machineCode(HttpStatus.CONTENT_TOO_LARGE);
    public static final String MESSAGE = "The request body is larger than " + MAX_BODY_BYTES + " bytes";

    public RequestBodyTooLargeException() {
        super(MESSAGE);
    }
}
