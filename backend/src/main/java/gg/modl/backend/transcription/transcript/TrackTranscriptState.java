package gg.modl.backend.transcription.transcript;

import gg.modl.backend.transcription.job.TranscriptionJob;
import gg.modl.backend.transcription.job.TranscriptionJobStatus;
import org.jspecify.annotations.Nullable;

public enum TrackTranscriptState {
    NOT_REQUESTED,
    QUEUED,
    RUNNING,
    DONE,
    FAILED,
    SKIPPED;

    static TrackTranscriptState of(@Nullable TranscriptionJob job, boolean transcribed) {
        if (job != null && !job.status().settled()) {
            return job.status() == TranscriptionJobStatus.RUNNING ? RUNNING : QUEUED;
        }
        if (transcribed) {
            return DONE;
        }
        if (job == null) {
            return NOT_REQUESTED;
        }
        return switch (job.status()) {
            case QUEUED -> QUEUED;
            case RUNNING -> RUNNING;
            case DONE -> DONE;
            case FAILED -> FAILED;
            case SKIPPED -> SKIPPED;
        };
    }

    public boolean pending() {
        return this == QUEUED || this == RUNNING;
    }
}
