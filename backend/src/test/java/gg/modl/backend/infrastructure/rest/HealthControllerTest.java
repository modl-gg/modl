package gg.modl.backend.infrastructure.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.overload.PublicPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HealthControllerTest {

    @Test
    void theTimestampComesFromTheClock() {
        Instant now = Instant.parse("2026-06-15T13:58:00Z");
        HealthController controller = new HealthController(Clock.fixed(now, ZoneOffset.UTC), new PublicPort());

        ResponseEntity<Map<String, Object>> response = controller.health();

        Map<String, Object> body = response.getBody();
        assertEquals(Map.of("status", "ok", "timestamp", now.toEpochMilli()), body);
    }

    @Test
    void aPublicPortThatServesNobodyIsNotHealthy() {
        PublicPort publicPort = mock(PublicPort.class);
        when(publicPort.isServing()).thenReturn(false);
        HealthController controller = new HealthController(Clock.systemUTC(), publicPort);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, controller.health().getStatusCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, controller.healthHead().getStatusCode());
    }
}
