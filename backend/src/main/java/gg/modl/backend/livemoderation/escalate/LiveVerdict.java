package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.analysis.ModerationVerdict;
import gg.modl.backend.ai.analysis.ReportEvidence;
import java.util.Optional;

public record LiveVerdict(ModerationVerdict verdict, ReportEvidence evidence) {
    public Optional<String> outcomeTarget() {
        return Optional.ofNullable(verdict.result().getSuggestedAction()).map(action -> Integer.toString(action.getPunishmentTypeId()));
    }

    public boolean violation() {
        return verdict.result().hasViolation();
    }
}
