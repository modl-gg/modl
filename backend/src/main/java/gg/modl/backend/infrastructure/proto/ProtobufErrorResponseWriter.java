package gg.modl.backend.infrastructure.proto;

import gg.modl.backend.infrastructure.rest.ApiVersion;
import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.proto.modl.v1.RetryMetadata;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

@Component
public class ProtobufErrorResponseWriter {
    private static final long MILLIS_PER_SECOND = 1000L;

    public boolean shouldWriteProtobuf(HttpServletRequest request) {
        ClassifiedRoute route = protobufDecisionRoute(request);
        if (route.apiVersion() == ApiVersion.V3) {
            return true;
        }
        if (route.apiVersion() == ApiVersion.V1 || (route.apiVersion() == ApiVersion.V2 && route.isMinecraftApi())) {
            return false;
        }
        return acceptsProtobuf(Collections.list(request.getHeaders(HttpHeaders.ACCEPT)));
    }

    public void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        send(response, status, error(status, code, message));
    }

    public void writeRetryingAfter(HttpServletResponse response, int status, String code, String message, long seconds)
        throws IOException {
        send(response, status, error(status, code, message)
            .setRetryMetadata(RetryMetadata.newBuilder().setRetryAfterSeconds(seconds).setRetryAfterMs(seconds * MILLIS_PER_SECOND)));
    }

    private static ApiError.Builder error(int status, String code, String message) {
        return ApiError.newBuilder()
            .setStatusCode(status)
            .setCode(code)
            .setMessage(message);
    }

    private static void send(HttpServletResponse response, int status, ApiError.Builder error) throws IOException {
        response.setStatus(status);
        response.setContentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);
        error.build().writeTo(response.getOutputStream());
    }

    private boolean acceptsProtobuf(List<String> acceptHeaders) {
        if (acceptHeaders.isEmpty()) {
            return false;
        }
        for (String header : acceptHeaders) {
            for (MediaType mediaType : mediaTypesOrNone(header)) {
                if (mediaType.isCompatibleWith(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
                    || mediaType.isCompatibleWith(ProtobufMediaTypes.APPLICATION_PROTOBUF)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<MediaType> mediaTypesOrNone(String header) {
        try {
            return MediaType.parseMediaTypes(header);
        } catch (InvalidMediaTypeException unparsable) {
            return List.of();
        }
    }

    private ClassifiedRoute protobufDecisionRoute(HttpServletRequest request) {
        Object errorPath = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (errorPath instanceof String originalPath && !originalPath.isBlank()) {
            return RouteGroups.classifyPath(originalPath);
        }
        return RouteGroups.classify(request);
    }
}
