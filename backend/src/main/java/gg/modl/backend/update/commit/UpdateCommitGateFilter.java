package gg.modl.backend.update.commit;

import gg.modl.backend.infrastructure.exception.FilterErrorResponse;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.update.UpdateErrors;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

public class UpdateCommitGateFilter extends OncePerRequestFilter {
    static final long RETRY_AFTER_SECONDS = 2;
    private static final String STARTING_MESSAGE = "modl is finishing an update; try again shortly";

    private final UpdateGate gate;
    private final ProtobufErrorResponseWriter protobufErrors;

    public UpdateCommitGateFilter(UpdateGate gate, ProtobufErrorResponseWriter protobufErrors) {
        this.gate = gate;
        this.protobufErrors = protobufErrors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        if (gate.closed() && !RouteGroups.classify(request).isOperational()) {
            reject(request, response);
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(RETRY_AFTER_SECONDS));
        if (protobufErrors.shouldWriteProtobuf(request)) {
            protobufErrors.writeRetryingAfter(response, HttpStatus.SERVICE_UNAVAILABLE.value(), UpdateErrors.STARTING,
                STARTING_MESSAGE, RETRY_AFTER_SECONDS);
        } else {
            FilterErrorResponse.writeJsonRetryingAfter(response, HttpStatus.SERVICE_UNAVAILABLE, STARTING_MESSAGE,
                UpdateErrors.STARTING, RETRY_AFTER_SECONDS);
        }
    }
}
