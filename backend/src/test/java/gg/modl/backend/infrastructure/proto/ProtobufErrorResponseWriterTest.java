package gg.modl.backend.infrastructure.proto;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

class ProtobufErrorResponseWriterTest {
    private static final String V2_ROUTE = "/v2/players";
    private static final String MALFORMED_ACCEPT = "/;;";

    private final ProtobufErrorResponseWriter writer = new ProtobufErrorResponseWriter();

    @Test
    void readsEveryAcceptHeaderPastAnUnparsableOne() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", V2_ROUTE);
        request.addHeader(HttpHeaders.ACCEPT, MALFORMED_ACCEPT);
        request.addHeader(HttpHeaders.ACCEPT, ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);

        assertTrue(writer.shouldWriteProtobuf(request));
    }

    @Test
    void answersJsonWhenNoAcceptHeaderNamesProtobuf() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", V2_ROUTE);
        request.addHeader(HttpHeaders.ACCEPT, MALFORMED_ACCEPT);
        request.addHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);

        assertFalse(writer.shouldWriteProtobuf(request));
    }
}
