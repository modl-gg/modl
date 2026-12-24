package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.livemoderation.episode.EpisodeCandidate;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.escalate.LiveEvidence;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

record PendingEscalation(LiveModerationSettings settings, EpisodeCandidate candidate, List<WindowLine> context,
                         Set<LiveAlertKind> alerts, String fingerprint) {
    private static final Comparator<WindowLine> IN_ORDER =
        Comparator.comparing(WindowLine::sentAt).thenComparingLong(WindowLine::chatLogId);

    PendingEscalation {
        context = List.copyOf(context);
        alerts = Set.copyOf(alerts);
    }

    ReportEvidence evidence() {
        return LiveEvidence.of(candidate.username(), lines());
    }

    List<WindowLine> lines() {
        Set<WindowLine> lines = new LinkedHashSet<>(context);
        candidate.signals().stream().map(LiveSignal::line).forEach(lines::add);
        return lines.stream().filter(WindowLine::quotable).sorted(IN_ORDER).toList();
    }
}
