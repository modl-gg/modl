package gg.modl.backend.infrastructure.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class HttpErrorMappingTest {

    @Test
    void everyContentTooLargeAnswerCarriesOneCode() {
        assertEquals("PAYLOAD_TOO_LARGE", HttpErrorMapping.machineCode(HttpStatus.CONTENT_TOO_LARGE));
    }
}
