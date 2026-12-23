package gg.modl.backend.settings.acknowledgement;

import gg.modl.backend.settings.SettingsFailures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public record ProcessingAcknowledgements(List<ProcessingAcknowledgement> recorded) {
    public static final ProcessingAcknowledgements NONE = new ProcessingAcknowledgements(List.of());

    public ProcessingAcknowledgements {
        recorded = recorded == null ? List.of() : List.copyOf(recorded);
    }

    public boolean holds(AcknowledgementKind kind) {
        return find(kind).filter(ProcessingAcknowledgement::current).isPresent();
    }

    public void require(AcknowledgementKind kind) {
        if (!holds(kind)) {
            throw SettingsFailures.acknowledgementRequired(kind.description());
        }
    }

    public Optional<ProcessingAcknowledgement> find(AcknowledgementKind kind) {
        return recorded.stream().filter(acknowledgement -> acknowledgement.kind() == kind).findFirst();
    }

    public ProcessingAcknowledgements with(Collection<AcknowledgementInput> inputs, Set<AcknowledgementKind> accepted,
                                           String acknowledgedBy, Instant now) {
        Map<AcknowledgementKind, ProcessingAcknowledgement> next = new EnumMap<>(AcknowledgementKind.class);
        recorded.forEach(acknowledgement -> next.put(acknowledgement.kind(), acknowledgement));
        for (AcknowledgementInput input : inputs) {
            if (!accepted.contains(input.kind()) || input.textRevision() < input.kind().textRevision()) {
                throw SettingsFailures.acknowledgementRequired(input.kind().description());
            }
            if (!holds(input.kind())) {
                next.put(input.kind(), new ProcessingAcknowledgement(input.kind(), input.textRevision(), acknowledgedBy,
                    now.toEpochMilli()));
            }
        }
        return new ProcessingAcknowledgements(new ArrayList<>(next.values()));
    }

    public List<AcknowledgementKind> addedSince(ProcessingAcknowledgements before) {
        return recorded.stream()
            .filter(ProcessingAcknowledgement::current)
            .map(ProcessingAcknowledgement::kind)
            .filter(kind -> !before.holds(kind))
            .toList();
    }
}
