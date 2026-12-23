package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AIAnalysisResult;
import java.util.List;

public record ModerationVerdict(AIAnalysisResult result, List<EvidenceLine> quotedLines, ReportEvidence evidence) {
    public ModerationVerdict {
        quotedLines = List.copyOf(quotedLines);
    }

    public boolean quotesSubjectChat() {
        return quotedLines.stream().anyMatch(line -> line instanceof ChatLineEvidence && line.bySubject());
    }

    public boolean quotesActionGradeSubjectVoice() {
        return quotedLines.stream()
            .anyMatch(line -> line instanceof VoiceLineEvidence voice && voice.bySubject() && voice.trust().supportsAutomatedAction());
    }
}
