package gg.modl.backend.ai.decision;

import gg.modl.backend.punishment.repository.PunishmentRepository;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PunishedOffences {
    static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(1);

    private final PunishmentRepository punishments;

    public boolean covers(String playerId, Instant offenceAt) {
        Instant earliest = offenceAt.minus(CLOCK_TOLERANCE);
        return punishments.findByPlayer(playerId).stream()
            .anyMatch(punishment -> !punishment.getIssued().isBefore(earliest));
    }
}
