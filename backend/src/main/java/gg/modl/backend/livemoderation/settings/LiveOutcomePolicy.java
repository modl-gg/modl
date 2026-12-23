package gg.modl.backend.livemoderation.settings;

import gg.modl.backend.screening.settings.ScreeningKind;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record LiveOutcomePolicy(
    List<OutcomeRule> rules,
    Set<LiveAlertKind> alerts,
    int automodTicketsPerDay,
    @Nullable Double ticketWithoutEscalation,
    boolean automodWebhook
) {
    public static final double DEFAULT_TICKET_WITHOUT_ESCALATION = 0.97;
    public static final LiveOutcomePolicy DEFAULTS = new LiveOutcomePolicy(List.of(), EnumSet.allOf(LiveAlertKind.class), 50,
        DEFAULT_TICKET_WITHOUT_ESCALATION, false);

    public LiveOutcomePolicy {
        rules = rules == null ? List.of() : List.copyOf(rules);
        alerts = alerts == null ? Set.of() : Set.copyOf(alerts);
        automodTicketsPerDay = Math.max(1, Math.min(1_000, automodTicketsPerDay));
    }

    public boolean ticketsWithoutEscalation(ScreeningKind screenedBy, double score) {
        return screenedBy == ScreeningKind.MODERATION_API && ticketWithoutEscalation != null && score >= ticketWithoutEscalation;
    }

    public Optional<OutcomeRule> ruleFor(String outcomeTarget) {
        return rules.stream().filter(rule -> rule.outcomeTarget().equals(outcomeTarget)).findFirst();
    }

    public boolean acts(String outcomeTarget) {
        return ruleFor(outcomeTarget).filter(rule -> rule.mode() == LiveOutcomeMode.ACT).isPresent();
    }

    public LiveOutcomePolicy demoted(String outcomeTarget) {
        List<OutcomeRule> demoted = rules.stream()
            .map(rule -> rule.outcomeTarget().equals(outcomeTarget) ? new OutcomeRule(outcomeTarget, LiveOutcomeMode.FLAG, null) : rule)
            .toList();
        return new LiveOutcomePolicy(demoted, alerts, automodTicketsPerDay, ticketWithoutEscalation, automodWebhook);
    }

    public record OutcomeRule(String outcomeTarget, LiveOutcomeMode mode, @Nullable Integer maxMinutes) {
        public static final int MIN_MINUTES = 5;
        public static final int MAX_MINUTES = 60;
        public static final int DEFAULT_MINUTES = 15;

        public OutcomeRule {
            outcomeTarget = Objects.requireNonNullElse(outcomeTarget, "");
            mode = Objects.requireNonNullElse(mode, LiveOutcomeMode.FLAG);
            maxMinutes = mode == LiveOutcomeMode.ACT && maxMinutes != null
                ? Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, maxMinutes))
                : null;
        }
    }
}
