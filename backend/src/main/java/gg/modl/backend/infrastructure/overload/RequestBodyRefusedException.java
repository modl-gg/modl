package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.exception.HttpErrorMapping;
import java.io.IOException;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;

public final class RequestBodyRefusedException extends IOException {
    private static final int MAX_CAUSES = 10;

    private final HttpStatus status;
    private final String userMessage;

    private RequestBodyRefusedException(HttpStatus status, String userMessage) {
        super(userMessage);
        this.status = status;
        this.userMessage = userMessage;
    }

    static RequestBodyRefusedException tooLarge(BodyLimit limit) {
        return new RequestBodyRefusedException(HttpStatus.CONTENT_TOO_LARGE,
            "The request body is larger than " + limit.maxBytes() + " bytes");
    }

    static RequestBodyRefusedException tooManyValues(int maxValues) {
        return new RequestBodyRefusedException(HttpStatus.CONTENT_TOO_LARGE, "The request body holds more than " + maxValues + " values");
    }

    static RequestBodyRefusedException tooSlow() {
        return new RequestBodyRefusedException(HttpStatus.REQUEST_TIMEOUT, "The request body did not arrive in time");
    }

    static RequestBodyRefusedException malformed() {
        return new RequestBodyRefusedException(HttpStatus.BAD_REQUEST, "The request body cannot be read");
    }

    static RequestBodyRefusedException overloaded() {
        return new RequestBodyRefusedException(HttpStatus.SERVICE_UNAVAILABLE, Refusals.OVERLOADED_MESSAGE);
    }

    public static Optional<RequestBodyRefusedException> in(@Nullable Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSES; depth++) {
            if (cause instanceof RequestBodyRefusedException refused) {
                return Optional.of(refused);
            }
            cause = cause.getCause();
        }
        return Optional.empty();
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return status == HttpStatus.SERVICE_UNAVAILABLE ? Refusals.OVERLOADED_CODE : HttpErrorMapping.machineCode(status);
    }

    public String userMessage() {
        return userMessage;
    }

    public boolean isOverload() {
        return status == HttpStatus.SERVICE_UNAVAILABLE;
    }
}
