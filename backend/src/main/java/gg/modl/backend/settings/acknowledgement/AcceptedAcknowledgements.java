package gg.modl.backend.settings.acknowledgement;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public final class AcceptedAcknowledgements {
    private final Set<AcknowledgementKind> kinds;
    private final Map<AcknowledgementKind, Predicate<String>> subjects;

    private AcceptedAcknowledgements(Set<AcknowledgementKind> kinds, Map<AcknowledgementKind, Predicate<String>> subjects) {
        this.kinds = kinds;
        this.subjects = subjects;
    }

    public static AcceptedAcknowledgements of(EnumSet<AcknowledgementKind> kinds) {
        return new AcceptedAcknowledgements(Collections.unmodifiableSet(EnumSet.copyOf(kinds)), Map.of());
    }

    public AcceptedAcknowledgements withSubjects(AcknowledgementKind kind, Predicate<String> known) {
        Map<AcknowledgementKind, Predicate<String>> next = new EnumMap<>(AcknowledgementKind.class);
        next.putAll(subjects);
        next.put(kind, known);
        return new AcceptedAcknowledgements(kinds, Map.copyOf(next));
    }

    public Set<AcknowledgementKind> kinds() {
        return kinds;
    }

    boolean accepts(AcknowledgementInput input) {
        AcknowledgementKind kind = input.kind();
        String subject = input.subject();
        if (!kinds.contains(kind) || !kind.subject().accepts(subject)) {
            return false;
        }
        return subject == null || subjects.getOrDefault(kind, ignored -> false).test(subject);
    }
}
