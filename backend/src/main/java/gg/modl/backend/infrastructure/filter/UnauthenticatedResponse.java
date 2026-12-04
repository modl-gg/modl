package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.infrastructure.exception.FilterErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;

final class UnauthenticatedResponse {
    private static final String MESSAGE = "Authentication required";

    private UnauthenticatedResponse() {
    }

    static void write(HttpServletResponse response) throws IOException {
        FilterErrorResponse.writeJson(response, HttpStatus.UNAUTHORIZED, MESSAGE);
    }
}
