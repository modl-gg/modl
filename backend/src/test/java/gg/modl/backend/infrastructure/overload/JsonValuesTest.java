package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class JsonValuesTest {
    private static final int MAX_VALUES = 1_000;

    @Test
    void ordinaryJsonPasses() throws IOException {
        assertThat(count("{\"reason\": \"He said \\\"[{,\\\" twice\", \"points\": -1.5e+3, \"public\": true, \"note\": null}"))
            .isLessThan(10);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0,", "{},", "[],", "\"\",", "{\"a\":1},"})
    void manySmallValuesAreRefused(String value) {
        assertThatThrownBy(() -> count("[" + value.repeat(MAX_VALUES) + "0]"))
            .isInstanceOfSatisfying(RequestBodyRefusedException.class,
                refusal -> assertThat(refusal.status()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE));
    }

    @Test
    void asManyValuesAsAllowedPass() throws IOException {
        assertThat(count("[" + "0,".repeat(MAX_VALUES - 3) + "0]")).isLessThanOrEqualTo(MAX_VALUES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'a':1}", "{\"a\":1}}", "[1;2]", "/* [ */ 1", "#1"})
    void jsonOnlyALenientParserReadsIsRefused(String json) {
        assertMalformed(json, StandardCharsets.UTF_8);
    }

    @Test
    void otherEncodingsCannotHideValues() {
        assertMalformed("[1,2]", StandardCharsets.UTF_16LE);
        assertMalformed("[1,2]", StandardCharsets.UTF_16);
    }

    @Test
    void deepNestingIsRefused() {
        assertMalformed("[".repeat(100), StandardCharsets.UTF_8);
    }

    private static void assertMalformed(String json, Charset charset) {
        assertThatThrownBy(() -> JsonValues.count(new ByteArrayInputStream(json.getBytes(charset)), MAX_VALUES))
            .isInstanceOfSatisfying(RequestBodyRefusedException.class,
                refusal -> assertThat(refusal.status()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static int count(String json) throws IOException {
        return JsonValues.count(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), MAX_VALUES);
    }
}
