package gg.modl.backend.voice.settings;

public record VoiceEvidenceAcknowledgement(int textRevision, String acknowledgedBy, long acknowledgedAt) {
    public static final int CURRENT_TEXT_REVISION = 1;

    public boolean current() {
        return textRevision == CURRENT_TEXT_REVISION;
    }
}
