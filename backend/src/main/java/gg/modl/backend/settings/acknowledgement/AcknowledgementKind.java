package gg.modl.backend.settings.acknowledgement;

public enum AcknowledgementKind {
    VOICE_EVIDENCE(2, "voice evidence", AcknowledgementSubject.NONE),
    REPORT_TRANSCRIPTION(1, "report transcription", AcknowledgementSubject.NONE),
    LIVE_TRANSCRIPTION(2, "live transcription", AcknowledgementSubject.NONE),
    PUBLIC_SCREENING(1, "public screening", AcknowledgementSubject.HOST),
    PROVIDER_TRAINING(1, "provider training", AcknowledgementSubject.PROVIDER);

    private final int textRevision;
    private final String description;
    private final AcknowledgementSubject subject;

    AcknowledgementKind(int textRevision, String description, AcknowledgementSubject subject) {
        this.textRevision = textRevision;
        this.description = description;
        this.subject = subject;
    }

    public int textRevision() {
        return textRevision;
    }

    public String description() {
        return description;
    }

    public AcknowledgementSubject subject() {
        return subject;
    }
}
