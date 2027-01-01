package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.exception.FilterErrorResponse;
import gg.modl.backend.infrastructure.exception.HttpErrorMapping;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class Refusals {
    public static final String OVERLOADED_CODE = "OVERLOADED";
    public static final String OVERLOADED_MESSAGE = "The server is busy. Try again shortly.";
    public static final long RETRY_AFTER_SECONDS = 2;
    private static final String NOT_FOUND_MESSAGE = "Not found";
    private static final String FORM_MESSAGE = "Unsupported media type";

    private final ProtobufErrorResponseWriter protobufErrors;

    void overloaded(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(RETRY_AFTER_SECONDS));
        if (protobufErrors.shouldWriteProtobuf(request)) {
            protobufErrors.writeRetryingAfter(response, status.value(), OVERLOADED_CODE, OVERLOADED_MESSAGE, RETRY_AFTER_SECONDS);
        } else {
            FilterErrorResponse.writeJsonRetryingAfter(response, status, OVERLOADED_MESSAGE, OVERLOADED_CODE, RETRY_AFTER_SECONDS);
        }
    }

    void refused(HttpServletRequest request, HttpServletResponse response, RequestBodyRefusedException refusal) throws IOException {
        if (refusal.isOverload()) {
            overloaded(request, response);
        } else {
            write(request, response, refusal.status(), refusal.code(), refusal.userMessage());
        }
    }

    void unsupportedForm(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpStatus status = HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        write(request, response, status, HttpErrorMapping.machineCode(status), FORM_MESSAGE);
    }

    void notForPlugins(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpStatus status = HttpStatus.NOT_FOUND;
        write(request, response, status, HttpErrorMapping.machineCode(status), NOT_FOUND_MESSAGE);
    }

    private void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code, String message)
        throws IOException {
        if (protobufErrors.shouldWriteProtobuf(request)) {
            protobufErrors.write(response, status.value(), code, message);
        } else {
            FilterErrorResponse.writeJson(response, status, message, code);
        }
    }
}
