package gg.modl.backend.settings.acknowledgement;

import java.time.Instant;

public record ProcessingAcknowledgement(AcknowledgementKind kind, int textRevision, String acknowledgedBy, long acknowledgedAt) {
    public boolean current() {
        return textRevision >= kind.textRevision();
    }

    public Instant acknowledgedAtInstant() {
        return Instant.ofEpochMilli(acknowledgedAt);
    }
}
