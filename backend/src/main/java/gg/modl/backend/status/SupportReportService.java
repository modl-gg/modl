package gg.modl.backend.status;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class SupportReportService {
    private final List<StatusContributor> contributors;
    private final Clock clock;

    public SupportReport report() {
        List<StatusFact> facts = new ArrayList<>();
        for (StatusContributor contributor : contributors) {
            facts.addAll(factsOf(contributor));
        }
        facts.sort(Comparator.comparing((StatusFact fact) -> fact.item().section()).thenComparing(StatusFact::item));
        return new SupportReport(facts, clock.instant());
    }

    private static List<StatusFact> factsOf(StatusContributor contributor) {
        try {
            return contributor.facts();
        } catch (RuntimeException e) {
            log.warn("Could not read the status from {}", contributor.getClass().getSimpleName(), e);
            String reason = "could not be read (" + e.getClass().getSimpleName() + ")";
            return contributor.items().stream().map(item -> item.problem(reason)).toList();
        }
    }
}
