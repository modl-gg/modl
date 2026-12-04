package gg.modl.backend.hostedimport.model;

import java.util.List;
import java.util.Optional;

public enum PhaseOrder {
    TICKETS_AFTER_LINKS(List.of(ImportPhase.VERIFY, ImportPhase.BEGIN, ImportPhase.CONFIGURATION, ImportPhase.FILES,
        ImportPhase.PLAYERS, ImportPhase.LINKS, ImportPhase.TICKETS, ImportPhase.REPLAYS, ImportPhase.CHAT_LOGS,
        ImportPhase.COMMAND_LOGS, ImportPhase.AUDIT_LOGS, ImportPhase.ACCESS, ImportPhase.SUBSCRIPTIONS, ImportPhase.FINISH)),
    TICKETS_FIRST(List.of(ImportPhase.values()));

    private final List<ImportPhase> sequence;

    PhaseOrder(List<ImportPhase> sequence) {
        this.sequence = sequence;
    }

    static PhaseOrder ofStored(ImportPhase phase) {
        return phase.compareTo(ImportPhase.TICKETS) < 0 ? TICKETS_FIRST : TICKETS_AFTER_LINKS;
    }

    public Optional<ImportPhase> after(ImportPhase phase) {
        return remainingFrom(phase).stream().skip(1).findFirst();
    }

    public List<ImportPhase> remainingFrom(ImportPhase phase) {
        int position = sequence.indexOf(phase);
        if (position < 0) {
            throw new IllegalArgumentException("The import phase " + phase + " is not in the order " + name());
        }
        return sequence.subList(position, sequence.size());
    }
}
