package gg.modl.backend.voice.settings;

import gg.modl.backend.settings.acknowledgement.AcknowledgementKind;

public record VoiceEvidenceAcknowledgement(int textRevision, String acknowledgedBy, long acknowledgedAt) {
    public static final int CURRENT_TEXT_REVISION = AcknowledgementKind.VOICE_EVIDENCE.textRevision();

    public boolean current() {
        return textRevision == CURRENT_TEXT_REVISION;
    }
}
