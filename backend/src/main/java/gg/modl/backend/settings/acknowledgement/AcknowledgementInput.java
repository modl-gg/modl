package gg.modl.backend.settings.acknowledgement;

import org.jspecify.annotations.Nullable;

public record AcknowledgementInput(AcknowledgementKind kind, int textRevision, @Nullable String subject) {
    public AcknowledgementInput(AcknowledgementKind kind, int textRevision) {
        this(kind, textRevision, null);
    }
}
