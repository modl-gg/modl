package gg.modl.backend.transcription.transcript;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.transcription.job.TranscriptionJob;
import gg.modl.backend.transcription.job.TranscriptionJobStatus;
import gg.modl.backend.transcription.job.TranscriptionRequester;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClipTranscriptionTest {
    private static final Instant NOW = Instant.parse("2026-06-15T14:00:00Z");
    private static final VoiceTranscript WINDOWED = new VoiceTranscript("clip", 1, "speaches", "whisper", "en", true, true, false, false,
        List.of(new TranscriptLine(0, 200, 600, "hello", 0.05, false, false)), NOW);

    @Test
    void aRequeuedTrackThatAlreadyHasATranscriptReportsItsJob() {
        assertThat(transcription(TranscriptionJobStatus.QUEUED).state(1)).isEqualTo(TrackTranscriptState.QUEUED);
        assertThat(transcription(TranscriptionJobStatus.RUNNING).state(1)).isEqualTo(TrackTranscriptState.RUNNING);
        assertThat(transcription(TranscriptionJobStatus.QUEUED).pending()).isTrue();
    }

    @Test
    void aSettledTrackWithATranscriptIsDone() {
        assertThat(transcription(TranscriptionJobStatus.FAILED).state(1)).isEqualTo(TrackTranscriptState.DONE);
        assertThat(transcription(TranscriptionJobStatus.DONE).state(1)).isEqualTo(TrackTranscriptState.DONE);
    }

    private static ClipTranscription transcription(TranscriptionJobStatus status) {
        TranscriptionJob job = TranscriptionJob.builder()
            .id("job")
            .clipId("clip")
            .trackIndex(1)
            .lane(TranscriptionLane.REPORT)
            .status(status)
            .requestedBy(TranscriptionRequester.STAFF)
            .fullTrack(true)
            .requestedAt(NOW)
            .createdAt(NOW)
            .updatedAt(NOW)
            .build();
        return new ClipTranscription("clip", List.of(WINDOWED), List.of(job));
    }
}
