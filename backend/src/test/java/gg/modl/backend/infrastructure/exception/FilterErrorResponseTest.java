package gg.modl.backend.infrastructure.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class FilterErrorResponseTest {
    private static final String NON_ASCII_MESSAGE = "Zugriff verweigert: Größe überschritten ✓";

    @Test
    void aFilterErrorIsUtf8JsonWithoutALatin1Charset() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterErrorResponse.writeJson(response, HttpStatus.UNAUTHORIZED, NON_ASCII_MESSAGE);

        MediaType contentType = MediaType.parseMediaType(response.getContentType());
        assertThat(contentType.isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(contentType.getCharset()).isNull();
        assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);

        JsonNode body = JsonMapper.builder().build()
            .readTree(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8));
        assertThat(body.get("message").asString()).isEqualTo(NON_ASCII_MESSAGE);
        assertThat(body.get("error").asString()).isEqualTo(NON_ASCII_MESSAGE);
        assertThat(body.get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("status").asInt()).isEqualTo(401);
    }

    @Test
    void aRetryingFilterErrorKeepsItsCodeAndDelayInUtf8Json() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterErrorResponse.writeJsonRetryingAfter(response, HttpStatus.TOO_MANY_REQUESTS, NON_ASCII_MESSAGE, 30);

        JsonNode body = JsonMapper.builder().build()
            .readTree(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8));
        assertThat(body.get("message").asString()).isEqualTo(NON_ASCII_MESSAGE);
        assertThat(body.get("code").asString()).isEqualTo(HttpErrorMapping.machineCode(HttpStatus.TOO_MANY_REQUESTS));
        assertThat(body.get("retryAfterSeconds").asLong()).isEqualTo(30);
    }
}
