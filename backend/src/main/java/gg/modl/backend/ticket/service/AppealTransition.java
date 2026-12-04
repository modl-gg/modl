package gg.modl.backend.ticket.service;

import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import org.jspecify.annotations.Nullable;

public record AppealTransition(
    String appealId,
    @Nullable String punishmentId,
    @Nullable AppealWorkflowStatus current,
    @Nullable AppealWorkflowStatus next
) {
    public boolean reopens() {
        return punishmentId != null && next != null && !next.isTerminal() && current != null && current.isTerminal();
    }
}
