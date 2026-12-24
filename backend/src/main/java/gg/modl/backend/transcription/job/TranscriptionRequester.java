package gg.modl.backend.transcription.job;

public enum TranscriptionRequester {
    REPORT,
    STAFF,
    ON_OPEN;

    public boolean automatic() {
        return this != STAFF;
    }
}
