package gg.modl.backend.livemoderation.escalate;

import gg.modl.backend.ai.analysis.ChatLineEvidence;
import gg.modl.backend.ai.analysis.EvidenceLine;
import gg.modl.backend.ai.analysis.ReportEvidence;
import gg.modl.backend.ai.analysis.SpeakerHandles;
import gg.modl.backend.ai.analysis.VoiceLineEvidence;
import gg.modl.backend.livemoderation.ingest.SpokenLine;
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
            evidence.add(lineOf("L" + (index + 1), index, line, handles.handleOf(line.username())));
        }
        return new ReportEvidence(evidence);
    }

    private static EvidenceLine lineOf(String ref, int index, WindowLine line, String speaker) {
        SpokenLine spoken = line.spoken();
        if (spoken == null) {
            return new ChatLineEvidence(ref, index, line.sentAt().toEpochMilli(), speaker, cut(line.text()));
        }
        long startMs = line.sentAt().toEpochMilli();
        return new VoiceLineEvidence(ref, spoken.keptClipId(), spoken.speakerUuid(), spoken.lineKey(), startMs,
            startMs + Math.max(0, spoken.endMs() - spoken.startMs()), speaker, cut(line.text()), spoken.trust());
    }

    private static String cut(String text) {
        if (text.codePointCount(0, text.length()) <= MAX_LINE_CODE_POINTS) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, MAX_LINE_CODE_POINTS));
    }
}
