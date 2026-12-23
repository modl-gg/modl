package gg.modl.backend.settings.acknowledgement;

import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ProcessingAcknowledgement(AcknowledgementKind kind, int textRevision, String acknowledgedBy, long acknowledgedAt,
                                        @Nullable String subject) {
    public boolean current() {
        return textRevision == kind.textRevision();
    }

    public boolean covers(AcknowledgementKind wanted, @Nullable String wantedSubject) {
        return kind == wanted && Objects.equals(subject, wantedSubject);
    }

    public Instant acknowledgedAtInstant() {
        return Instant.ofEpochMilli(acknowledgedAt);
    }

    public String description() {
        return subject == null ? kind.description() : kind.description() + " (" + subject + ")";
    }
}
