package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.EvidenceLine;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.SpeakerHandles;
import gg.modl.backend.livemoderation.ingest.WindowLine;
import java.util.ArrayList;
import java.util.List;

public final class LiveEvidence {
    static final int MAX_LINE_CODE_POINTS = 256;

    private LiveEvidence() {
    }

    public static ReportEvidence of(String subjectName, List<WindowLine> lines) {
        SpeakerHandles handles = SpeakerHandles.forSubject(subjectName);
        List<EvidenceLine> evidence = new ArrayList<>(lines.size());
        for (int index = 0; index < lines.size(); index++) {
            WindowLine line = lines.get(index);
            evidence.add(new ChatLineEvidence("L" + (index + 1), index, line.sentAt().toEpochMilli(), handles.handleOf(line.username()),
                cut(line.text())));
        }
        return new ReportEvidence(evidence);
    }

    private static String cut(String text) {
        if (text.codePointCount(0, text.length()) <= MAX_LINE_CODE_POINTS) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, MAX_LINE_CODE_POINTS));
    }
}
