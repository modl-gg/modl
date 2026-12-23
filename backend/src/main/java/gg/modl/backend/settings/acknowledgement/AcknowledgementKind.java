package gg.modl.backend.settings.acknowledgement;

public enum AcknowledgementKind {
    VOICE_EVIDENCE(1, "voice evidence"),
    REPORT_TRANSCRIPTION(1, "report transcription"),
    LIVE_TRANSCRIPTION(1, "live transcription"),
    PUBLIC_SCREENING(1, "public screening"),
    PROVIDER_TRAINING(1, "provider training");

    private final int textRevision;
    private final String description;

    AcknowledgementKind(int textRevision, String description) {
        this.textRevision = textRevision;
        this.description = description;
    }

    public int textRevision() {
        return textRevision;
    }

    public String description() {
        return description;
    }
}
