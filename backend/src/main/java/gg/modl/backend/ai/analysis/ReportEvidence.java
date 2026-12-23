package gg.modl.backend.ai.analysis;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public record ReportEvidence(List<EvidenceLine> lines) {
    public static final ReportEvidence NONE = new ReportEvidence(List.of());

    public ReportEvidence {
        lines = List.copyOf(lines);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    public boolean hasChat() {
        return lines.stream().anyMatch(ChatLineEvidence.class::isInstance);
    }

    public boolean hasVoice() {
        return lines.stream().anyMatch(VoiceLineEvidence.class::isInstance);
    }

    public Optional<EvidenceLine> line(String ref) {
        return lines.stream().filter(line -> line.ref().equals(ref)).findFirst();
    }

    public ReportEvidence withoutVoice() {
        return new ReportEvidence(lines.stream().filter(line -> !(line instanceof VoiceLineEvidence)).toList());
    }

    public ReportEvidence keeping(Collection<String> refs) {
        Set<String> kept = Set.copyOf(refs);
        return new ReportEvidence(lines.stream().filter(line -> kept.contains(line.ref())).toList());
    }
}
