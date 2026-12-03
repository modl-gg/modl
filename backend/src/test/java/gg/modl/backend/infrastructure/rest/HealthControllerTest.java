package gg.modl.backend.infrastructure.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class HealthControllerTest {

    @Test
    void theTimestampComesFromTheClock() {
        Instant now = Instant.parse("2026-06-15T13:58:00Z");
        HealthController controller = new HealthController(Clock.fixed(now, ZoneOffset.UTC));

        ResponseEntity<Map<String, Object>> response = controller.health();

        Map<String, Object> body = response.getBody();
        assertEquals(Map.of("status", "ok", "timestamp", now.toEpochMilli()), body);
    }
}
