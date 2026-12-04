package gg.modl.backend.hostedimport.model;

import java.util.Optional;

public enum ImportPhase {
    VERIFY,
    BEGIN,
    CONFIGURATION,
    FILES,
    TICKETS,
    PLAYERS,
    LINKS,
    REPLAYS,
    CHAT_LOGS,
    COMMAND_LOGS,
    AUDIT_LOGS,
    ACCESS,
    SUBSCRIPTIONS,
    FINISH;

    public boolean grantsAccessFromHere() {
        return compareTo(ACCESS) >= 0;
    }

    public Optional<IssueCode> unfinishedIssue() {
        return switch (this) {
            case ACCESS -> Optional.of(IssueCode.STAFF_ACCESS_NOT_RESTORED);
            case SUBSCRIPTIONS -> Optional.of(IssueCode.SUBSCRIPTIONS_NOT_RESTORED);
            default -> Optional.empty();
        };
    }
}
