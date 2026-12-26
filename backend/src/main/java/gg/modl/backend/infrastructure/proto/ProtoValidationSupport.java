package gg.modl.backend.infrastructure.proto;

import gg.modl.proto.modl.v1.ApiError;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

public final class ProtoValidationSupport {
    private ProtoValidationSupport() {
    }

    public static @Nullable String optionalString(boolean present, String value) {
        return present ? value : null;
    }

    public static ResponseEntity<ApiError> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
            .contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF)
            .body(ApiError.newBuilder()
                .setStatusCode(status.value())
                .setCode(code)
                .setMessage(message)
                .build());
    }
}
