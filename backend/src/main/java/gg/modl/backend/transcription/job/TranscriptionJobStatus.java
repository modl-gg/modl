package gg.modl.backend.transcription.job;

import java.util.EnumSet;
import java.util.Set;

public enum TranscriptionJobStatus {
    QUEUED,
    RUNNING,
    DONE,
    FAILED,
    SKIPPED;

    public static final Set<TranscriptionJobStatus> UNSETTLED = Set.copyOf(EnumSet.of(QUEUED, RUNNING));

    public boolean settled() {
        return !UNSETTLED.contains(this);
    }
}
