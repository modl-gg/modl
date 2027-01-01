package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import jakarta.servlet.ServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestBodyFilterTest {
    private static final String PUBLIC_ROUTE = "/v1/public/appeals/codes";

    private final MemoryBudget budget = new MemoryBudget(MemoryBudget.SMALLEST);
    private final RequestBodyFilter filter = new RequestBodyFilter(budget, new Refusals(new ProtobufErrorResponseWriter()));
    private final AtomicReference<ServletRequest> passedOn = new AtomicReference<>();

    @Test
    void theControllerReadsTheBodyThatWasSent() throws Exception {
        MockHttpServletResponse response = send(json(PUBLIC_ROUTE, "{\"a\":1}"));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(passedOn.get().getInputStream().readAllBytes()).isEqualTo("{\"a\":1}".getBytes(StandardCharsets.UTF_8));
        assertThat(budget.used()).isZero();
    }

    @Test
    void aBodyOverTheRouteLimitIsRefused() throws Exception {
        MockHttpServletResponse response = send(json(PUBLIC_ROUTE, "\"" + "a".repeat((int) RequestBodyLimits.PUBLIC.maxBytes()) + "\""));

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentAsString()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"")
            .contains("The request body is larger than 65536 bytes");
        assertThat(passedOn.get()).isNull();
    }

    @Test
    void aNumberArrayIsRefusedBeforeItIsParsed() throws Exception {
        MockHttpServletResponse response = send(json(PUBLIC_ROUTE, "[" + "0,".repeat(20_000) + "0]"));

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(passedOn.get()).isNull();
        assertThat(budget.used()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {MediaType.APPLICATION_FORM_URLENCODED_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE + "; boundary=x"})
    void formsAreNeverParsed(String contentType) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ticket/SUPPORT-1");
        request.setContentType(contentType);
        request.setContent("a=b".getBytes(StandardCharsets.UTF_8));

        assertThat(send(request).getStatus()).isEqualTo(415);
        assertThat(passedOn.get()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {MediaType.APPLICATION_FORM_URLENCODED_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE + "; boundary=x"})
    void anEmptyFormIsNoForm(String contentType) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/minecraft/replays/confirm/1");
        request.setContentType(contentType);

        assertThat(send(request).getStatus()).isEqualTo(200);
        assertThat(passedOn.get().getInputStream().readAllBytes()).isEmpty();
    }

    @Test
    void anUploadIsStreamedToItsController() throws Exception {
        MockHttpServletRequest upload = new MockHttpServletRequest("PUT", "/v1/storage/objects/modl_instance/evidence/a.png");
        upload.setContent(new byte[(int) RequestBodyLimits.PUBLIC.maxBytes() * 2]);

        send(upload);

        assertThat(passedOn.get()).isSameAs(upload);
    }

    @Test
    void aBusyServerAnswersWithRetryAfter() throws Exception {
        budget.lease(RequestLane.PUBLIC).reserve(budget.shareOf(RequestLane.PUBLIC));

        MockHttpServletResponse response = send(json(PUBLIC_ROUTE, "\"" + "a".repeat(60_000) + "\""));

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("2");
        assertThat(response.getContentAsString()).contains("\"code\":\"OVERLOADED\"");
    }

    private MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (passed, answered) -> passedOn.set(passed));
        return response;
    }

    private static MockHttpServletRequest json(String path, String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }
}
