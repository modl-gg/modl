package gg.modl.backend.settings.acknowledgement;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.SettingsFailures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record ProcessingAcknowledgements(List<ProcessingAcknowledgement> recorded) {
    public static final ProcessingAcknowledgements NONE = new ProcessingAcknowledgements(List.of());

    public ProcessingAcknowledgements {
        recorded = recorded == null ? List.of() : List.copyOf(recorded);
    }

    public boolean holds(AcknowledgementKind kind) {
        return holds(kind, null);
    }

    public boolean holds(AcknowledgementKind kind, @Nullable String subject) {
        return find(kind, subject).filter(ProcessingAcknowledgement::current).isPresent();
    }

    public void require(AcknowledgementKind kind, @Nullable String subject) {
        if (!holds(kind, subject)) {
            throw SettingsFailures.acknowledgementRequired(kind.description());
        }
    }

    public Optional<ProcessingAcknowledgement> find(AcknowledgementKind kind, @Nullable String subject) {
        return recorded.stream().filter(acknowledgement -> acknowledgement.covers(kind, subject)).findFirst();
    }

    public ProcessingAcknowledgements with(Collection<AcknowledgementInput> inputs, Set<AcknowledgementKind> accepted,
                                           String acknowledgedBy, Instant now) {
        List<ProcessingAcknowledgement> next = new ArrayList<>(recorded);
        for (AcknowledgementInput input : inputs) {
            if (!accepted.contains(input.kind()) || !input.kind().subject().accepts(input.subject())) {
                throw new ValidationException("This acknowledgement is not accepted here");
            }
            if (input.textRevision() < input.kind().textRevision()) {
                throw SettingsFailures.acknowledgementRequired(input.kind().description());
            }
            if (input.textRevision() != input.kind().textRevision()) {
                throw new ValidationException("This acknowledgement names a warning text that was never published");
            }
            if (!holds(input.kind(), input.subject())) {
                next.removeIf(acknowledgement -> acknowledgement.covers(input.kind(), input.subject()));
                next.add(new ProcessingAcknowledgement(input.kind(), input.textRevision(), acknowledgedBy, now.toEpochMilli(),
                    input.subject()));
            }
        }
        return new ProcessingAcknowledgements(next);
    }

    public List<ProcessingAcknowledgement> addedSince(ProcessingAcknowledgements before) {
        return recorded.stream()
            .filter(ProcessingAcknowledgement::current)
            .filter(acknowledgement -> !before.holds(acknowledgement.kind(), acknowledgement.subject()))
            .toList();
    }
}
