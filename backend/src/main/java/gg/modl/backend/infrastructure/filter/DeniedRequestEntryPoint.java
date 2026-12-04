package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.infrastructure.exception.FilterErrorResponse;
import gg.modl.backend.infrastructure.exception.UnknownEndpoint;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

final class DeniedRequestEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
        throws IOException {
        if (RouteGroups.classify(request).isUnknownApi()) {
            FilterErrorResponse.writeJson(response, HttpStatus.NOT_FOUND,
                UnknownEndpoint.message(request.getMethod(), request.getRequestURI()));
            return;
        }
        UnauthenticatedResponse.write(response);
    }
}
