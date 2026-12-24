package gg.modl.backend.ai.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.transcription.transcript.ClipTranscription;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ReportEvidenceAssemblerTest {
    private static final String TARGET = "00000000-0000-4000-8000-000000000001";
    private static final String REPORTER = "00000000-0000-4000-8000-000000000002";
    private static final Instant CLIP_END = Instant.parse("2026-06-15T14:00:30Z");
    private static final int DURATION_MS = 30_000;

    private final ReportEvidenceAssembler assembler = new ReportEvidenceAssembler();

    @Test
    void voiceLinesJoinChatOnOneTimelineWithTheirOwnReferences() {
        ReportEvidence evidence = assembler.assemble(ticket(), true, voice(ServerKeyScope.FULL));

        assertThat(evidence.lines()).extracting(EvidenceLine::ref, EvidenceLine::source).containsExactly(
            tuple("V1", EvidenceSource.VOICE), tuple("L1", EvidenceSource.CHAT), tuple("V2", EvidenceSource.VOICE));
        VoiceLineEvidence subject = (VoiceLineEvidence) evidence.line("V1").orElseThrow();
        assertThat(subject.bySubject()).isTrue();
        assertThat(subject.trust().supportsAutomatedAction()).isTrue();
        assertThat(subject.startMs()).isEqualTo(CLIP_END.toEpochMilli() - DURATION_MS + 1_000);
        assertThat(evidence.line("V2").orElseThrow().bySubject()).isFalse();
    }

    @Test
    void voiceLinesFollowTheRecordedStartOfTheClip() {
        Instant recordedStart = CLIP_END.minusSeconds(50);

        ReportEvidence evidence = assembler.assemble(ticket(), true, voice(ServerKeyScope.FULL, recordedStart));

        assertThat(evidence.lines()).extracting(EvidenceLine::ref).containsExactly("V1", "V2", "L1");
        assertThat(((VoiceLineEvidence) evidence.line("V1").orElseThrow()).startMs()).isEqualTo(recordedStart.toEpochMilli() + 1_000);
    }

    @Test
    void voiceFromAMemberUploadIsNeverActionGrade() {
        ReportEvidence evidence = assembler.assemble(ticket(), true, voice(ServerKeyScope.BEHIND_PROXY));

        assertThat(((VoiceLineEvidence) evidence.line("V1").orElseThrow()).trust().supportsAutomatedAction()).isFalse();
    }

    @Test
    void chatCanBeLeftOutWhileVoiceStays() {
        ReportEvidence evidence = assembler.assemble(ticket(), false, voice(ServerKeyScope.FULL));

        assertThat(evidence.hasChat()).isFalse();
        assertThat(evidence.hasVoice()).isTrue();
        assertThat(assembler.assemble(ticket()).hasVoice()).isFalse();
    }

    private static Ticket ticket() {
        return Ticket.builder()
            .id("ticket")
            .reportedPlayer("Target")
            .reportedPlayerUuid(TARGET)
            .chatMessages(List.of(new Ticket.ChatMessage("stop it", CLIP_END.minusSeconds(20), "Reporter")))
            .build();
    }

    private static ReportVoice voice(ServerKeyScope scope) {
        return voice(scope, null);
    }

    private static ReportVoice voice(ServerKeyScope scope, @Nullable Instant recordedStart) {
        VoiceClip clip = VoiceClip.builder().id("clip").status(MediaStatus.COMPLETE).uploaderScope(scope).durationMs(DURATION_MS)
            .createdAt(CLIP_END).recordedStart(recordedStart).build();
        List<VoiceTranscript> transcripts = List.of(
            transcript(0, new TranscriptLine(0, 1_000, 2_000, "you are terrible", 0.05, false, false)),
            transcript(1, new TranscriptLine(0, 20_000, 21_000, "please stop", 0.05, false, false)));
        return new ReportVoice(List.of(new ReportVoice.Clip(clip, List.of(
            new VoiceClipSpeaker(0, TARGET, VoiceSpeakerRole.TARGET, 1_000),
            new VoiceClipSpeaker(1, REPORTER, VoiceSpeakerRole.REPORTER, 1_000)), new ClipTranscription("clip", transcripts, List.of()))),
            Map.of(REPORTER, "Reporter"));
    }

    private static VoiceTranscript transcript(int track, TranscriptLine line) {
        return new VoiceTranscript("clip", track, "speaches", "whisper", "en", true, true, false, true, List.of(line), CLIP_END);
    }
}
