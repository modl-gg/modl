package gg.modl.backend.ai.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.transcription.job.TranscriptionJob;
import gg.modl.backend.transcription.job.TranscriptionJobStatus;
import gg.modl.backend.transcription.job.TranscriptionRequester;
import gg.modl.backend.transcription.transcript.ClipTranscription;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.voice.data.VoiceClip;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class AnalysisRoundTest {
    private static final Instant CREATED = Instant.parse("2026-06-01T12:00:00Z");
    private static final ChatLineEvidence CHAT = new ChatLineEvidence("L1", 0, 0L, SpeakerHandles.SUBJECT, "bad chat");
    private static final VoiceLineEvidence VOICE = new VoiceLineEvidence("V1", "clip", "speaker", 0, 0L, 1_000L, SpeakerHandles.SUBJECT,
        "bad words", new VoiceSegmentTrust(true, true, true, false, 0.1, false, false));

    @Test
    void aChatOnlyReportIsAnalysedAtOnce() {
        assertThat(AnalysisRound.decide(ticket(null), ReportVoice.NONE, evidence(CHAT), CREATED).kind())
            .isEqualTo(AnalysisRound.Kind.FIRST);
    }

    @Test
    void aVoiceOnlyReportWaitsForItsTranscriptionWithoutADeadline() {
        Instant muchLater = CREATED.plus(AnalysisRound.VOICE_WAIT).plusSeconds(3_600);

        assertThat(AnalysisRound.decide(ticket(null), voice(TranscriptionJobStatus.QUEUED, false), ReportEvidence.NONE, muchLater).kind())
            .isEqualTo(AnalysisRound.Kind.WAIT);
        assertThat(AnalysisRound.decide(ticket(null), voice(TranscriptionJobStatus.DONE, true), evidence(VOICE), muchLater).kind())
            .isEqualTo(AnalysisRound.Kind.FIRST);
    }

    @Test
    void aMixedReportWaitsUntilTheDeadlineThenRunsOnChat() {
        ReportVoice pending = voice(TranscriptionJobStatus.RUNNING, false);

        assertThat(AnalysisRound.decide(ticket(null), pending, evidence(CHAT), CREATED.plusSeconds(60)).kind())
            .isEqualTo(AnalysisRound.Kind.WAIT);
        assertThat(AnalysisRound.decide(ticket(null), pending, evidence(CHAT), CREATED.plus(AnalysisRound.VOICE_WAIT)).kind())
            .isEqualTo(AnalysisRound.Kind.FIRST);
    }

    @Test
    void lateTranscriptsReRunAnUndecidedAnalysisOnce() {
        AIAnalysisResult first = result(List.of(), false);
        ReportVoice done = voice(TranscriptionJobStatus.DONE, true);

        AnalysisRound revision = AnalysisRound.decide(ticket(first), done, evidence(CHAT, VOICE), CREATED.plusSeconds(900));
        assertThat(revision.kind()).isEqualTo(AnalysisRound.Kind.REVISION);
        assertThat(revision.replacing()).isEqualTo(first.getCreatedAt());

        AIAnalysisResult revised = result(List.copyOf(done.transcribedTracks()), true);
        assertThat(AnalysisRound.decide(ticket(revised), done, evidence(CHAT, VOICE), CREATED.plusSeconds(901)).kind())
            .isEqualTo(AnalysisRound.Kind.NONE);
        assertThat(AnalysisRound.decide(ticket(result(List.of(), true)), done, evidence(CHAT, VOICE), CREATED.plusSeconds(901)).kind())
            .isEqualTo(AnalysisRound.Kind.NONE);
    }

    @Test
    void aDecidedAnalysisIsNeverRevised() {
        AIAnalysisResult applied = result(List.of(), false).toBuilder().punishmentId("p-1").build();

        assertThat(AnalysisRound.decide(ticket(applied), voice(TranscriptionJobStatus.DONE, true), evidence(CHAT, VOICE),
            CREATED.plusSeconds(900)).runs()).isFalse();
    }

    @Test
    void anAnalysisWaitsWhileTranscriptsAreStillComing() {
        assertThat(AnalysisRound.decide(ticket(result(List.of(), false)), voice(TranscriptionJobStatus.QUEUED, false), evidence(CHAT),
            CREATED.plusSeconds(900)).kind()).isEqualTo(AnalysisRound.Kind.NONE);
    }

    private static ReportVoice voice(TranscriptionJobStatus status, boolean transcribed) {
        VoiceClip clip = VoiceClip.builder().id("clip").status(MediaStatus.COMPLETE).build();
        TranscriptionJob job = TranscriptionJob.builder()
            .id("job")
            .clipId("clip")
            .trackIndex(0)
            .lane(TranscriptionLane.REPORT)
            .status(status)
            .requestedBy(TranscriptionRequester.REPORT)
            .createdAt(CREATED)
            .updatedAt(CREATED)
            .build();
        List<VoiceTranscript> transcripts = transcribed
            ? List.of(new VoiceTranscript("clip", 0, "speaches", "whisper", "en", true, true, false, true,
                List.of(new TranscriptLine(0, 0, 1_000, "bad words", 0.1, false, false)), CREATED))
            : List.of();
        return new ReportVoice(List.of(new ReportVoice.Clip(clip, List.of(), new ClipTranscription("clip", transcripts, List.of(job)))),
            Map.of());
    }

    private static AIAnalysisResult result(List<String> transcribedTracks, boolean revised) {
        return AIAnalysisResult.builder()
            .analysis("fine")
            .createdAt(CREATED.plusSeconds(30))
            .rawResponse("{}")
            .transcribedTracks(transcribedTracks)
            .revised(revised)
            .build();
    }

    private static Ticket ticket(@Nullable AIAnalysisResult analysis) {
        return Ticket.builder().id("ticket").created(CREATED).aiAnalysis(analysis).build();
    }

    private static ReportEvidence evidence(EvidenceLine... lines) {
        return new ReportEvidence(new ArrayList<>(List.of(lines)));
    }
}
