package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.livemoderation.repository.LiveOutcomeRepository;
import gg.modl.backend.livemoderation.repository.OutcomeCounts;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ReadinessCalculator {
    static final Duration WINDOW = Duration.ofDays(30);

    private final LiveOutcomeRepository outcomes;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public ReadinessCalculator(LiveOutcomeRepository outcomes, UnitOfWork unitOfWork, Clock clock) {
        this.outcomes = outcomes;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    public Map<String, OutcomeCounts> counts(String fingerprint) {
        Instant since = clock.instant().minus(WINDOW);
        return unitOfWork.report(() -> outcomes.countsByTarget(fingerprint, since));
    }

    public Readiness of(String outcomeTarget, String fingerprint) {
        OutcomeCounts counts = counts(fingerprint).getOrDefault(outcomeTarget, OutcomeCounts.NONE);
        return Readiness.of(outcomeTarget, counts.decided(), counts.agreed());
    }
}
