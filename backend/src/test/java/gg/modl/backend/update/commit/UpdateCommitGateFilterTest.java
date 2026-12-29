package gg.modl.backend.update.commit;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.update.UpdateErrors;
import gg.modl.proto.modl.v1.ApiError;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class UpdateCommitGateFilterTest {
    private final UpdateGate gate = new UpdateGate();

    @Test
    void holdsRequestsAndTheWebSocketHandshakeUntilCommit() throws Exception {
        holdGate();

        for (String path : new String[] {"/v1/panel/players", "/v1/realtime/ws", "/v2/minecraft/startup", "/"}) {
            MockHttpServletResponse response = call(path);
            assertThat(response.getStatus()).as(path).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("2");
            assertThat(response.getContentType()).as(path).startsWith("application/json");
            assertThat(response.getContentAsString()).contains("UPDATE_STARTING").contains("\"retryAfterSeconds\":2");
        }
    }

    @Test
    void holdsV3RequestsWithAProtobufError() throws Exception {
        holdGate();

        MockHttpServletResponse response = call("/v3/minecraft/probe");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("2");
        assertThat(response.getContentType()).isEqualTo(ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE);
        ApiError error = ApiError.parseFrom(response.getContentAsByteArray());
        assertThat(error.getStatusCode()).isEqualTo(503);
        assertThat(error.getCode()).isEqualTo(UpdateErrors.STARTING);
        assertThat(error.getRetryMetadata().getRetryAfterSeconds()).isEqualTo(2L);
        assertThat(error.getRetryMetadata().getRetryAfterMs()).isEqualTo(2000L);
    }

    @Test
    void healthStaysReachable() throws Exception {
        holdGate();

        assertThat(call("/actuator/health").getStatus()).isEqualTo(200);
        assertThat(call("/v1/health").getStatus()).isEqualTo(200);
        assertThat(call("/actuator/health/../../v1/panel/players").getStatus()).isEqualTo(503);
        assertThat(call("/v1/healthz").getStatus()).isEqualTo(503);
    }

    @Test
    void anOpenGateServesEverything() throws Exception {
        assertThat(call("/v1/panel/players").getStatus()).isEqualTo(200);
        holdGate();
        gate.open();
        assertThat(call("/v1/panel/players").getStatus()).isEqualTo(200);
    }

    private void holdGate() {
        gate.hold(UpdateTransaction.builder("id", TransactionKind.MANUAL, ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.1"),
            Instant.EPOCH).build());
    }

    private MockHttpServletResponse call(String path) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new UpdateCommitGateFilter(gate, new ProtobufErrorResponseWriter()).doFilter(new MockHttpServletRequest("GET", path), response, new MockFilterChain());
        return response;
    }
}
