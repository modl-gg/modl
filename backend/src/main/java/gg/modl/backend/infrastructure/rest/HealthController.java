package gg.modl.backend.infrastructure.rest;

import gg.modl.backend.infrastructure.overload.PublicPort;
import java.time.Clock;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.HEALTH)
@RequiredArgsConstructor
public class HealthController {
    private static final String STATUS = "status";
    private static final String TIMESTAMP = "timestamp";

    private final Clock clock;
    private final PublicPort publicPort;

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        return answer().body(Map.of(
            STATUS, publicPort.isServing() ? "ok" : "down",
            TIMESTAMP, clock.millis()
        ));
    }

    @RequestMapping(method = RequestMethod.HEAD)
    public ResponseEntity<Void> healthHead() {
        return answer().build();
    }

    private ResponseEntity.BodyBuilder answer() {
        return ResponseEntity.status(publicPort.isServing() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE);
    }
}
