package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AIAnalysisResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public record ModerationVerdict(AIAnalysisResult result, List<EvidenceLine> quotedLines, ReportEvidence evidence) {
    public ModerationVerdict {
        quotedLines = List.copyOf(quotedLines);
    }

    public boolean quotesSubjectChat() {
        return quotedLines.stream().anyMatch(line -> line instanceof ChatLineEvidence && line.bySubject());
    }

    public Optional<Instant> newestSubjectQuoteAt() {
        return quotedLines.stream()
            .filter(EvidenceLine::bySubject)
            .mapToLong(EvidenceLine::timeMs)
            .filter(timeMs -> timeMs > 0)
            .max()
            .stream()
            .mapToObj(Instant::ofEpochMilli)
            .findFirst();
    }

    public boolean quotesActionGradeSubjectVoice() {
        return quotedLines.stream()
            .anyMatch(line -> line instanceof VoiceLineEvidence voice && voice.bySubject() && voice.trust().supportsAutomatedAction());
    }
}
