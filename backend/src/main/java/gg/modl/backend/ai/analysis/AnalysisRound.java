package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ticket.data.Ticket;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record AnalysisRound(Kind kind, @Nullable Instant replacing) {
    public static final Duration VOICE_WAIT = Duration.ofMinutes(10);

    public enum Kind {
        FIRST,
        REVISION,
        WAIT,
        NONE
    }

    public static AnalysisRound decide(Ticket ticket, ReportVoice voice, ReportEvidence evidence, Instant now) {
        AIAnalysisResult existing = ticket.getAiAnalysis();
        if (existing == null) {
            return first(ticket, voice, evidence, now);
        }
        boolean newTranscripts = !existing.getTranscribedTracks().containsAll(voice.transcribedTracks());
        if (existing.mayBeRevised() && newTranscripts && !voice.pending() && !evidence.isEmpty()) {
            return new AnalysisRound(Kind.REVISION, existing.getCreatedAt());
        }
        return new AnalysisRound(Kind.NONE, null);
    }

    private static AnalysisRound first(Ticket ticket, ReportVoice voice, ReportEvidence evidence, Instant now) {
        if (voice.pending() && (!evidence.hasChat() || withinVoiceWait(ticket, now))) {
            return new AnalysisRound(Kind.WAIT, null);
        }
        return new AnalysisRound(evidence.isEmpty() ? Kind.NONE : Kind.FIRST, null);
    }

    private static boolean withinVoiceWait(Ticket ticket, Instant now) {
        Instant created = ticket.getCreated();
        return created != null && created.plus(VOICE_WAIT).isAfter(now);
    }

    public boolean runs() {
        return kind == Kind.FIRST || kind == Kind.REVISION;
    }
}
