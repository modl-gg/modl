package gg.modl.backend.infrastructure.exception;

import com.google.protobuf.Message;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

final class ErrorBodies {
    private ErrorBodies() {
    }

    static ResponseEntity<Object> json(ResponseEntity.BodyBuilder response, Object body) {
        return response.contentType(MediaType.APPLICATION_JSON).body(body);
    }

    static ResponseEntity<Object> protobuf(ResponseEntity.BodyBuilder response, Message body) {
        return response.contentType(ProtobufMediaTypes.APPLICATION_X_PROTOBUF).body(body);
    }
}
