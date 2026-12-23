package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.escalate.LiveEvidence;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import java.util.List;
import java.util.Set;

record PendingEscalation(LiveModerationSettings settings, EpisodeCandidate candidate, List<WindowLine> context,
                         Set<LiveAlertKind> alerts, String fingerprint) {
    PendingEscalation {
        context = List.copyOf(context);
        alerts = Set.copyOf(alerts);
    }

    ReportEvidence evidence() {
        return LiveEvidence.of(candidate.username(), context.isEmpty() ? signalLines() : context);
    }

    List<WindowLine> signalLines() {
        return candidate.signals().stream().map(LiveSignal::line).distinct().toList();
    }
}
