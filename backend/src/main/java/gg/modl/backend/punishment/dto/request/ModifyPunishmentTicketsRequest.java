package gg.modl.backend.punishment.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record ModifyPunishmentTicketsRequest(
    @Nullable List<String> addTicketIds,
    @Nullable List<String> removeTicketIds,
    boolean modifyAssociatedTickets,
    @Nullable String issuerName,
    @Nullable String issuerId
) {
    public boolean changesTicketStatus() {
        return modifyAssociatedTickets && (hasEntries(addTicketIds) || hasEntries(removeTicketIds));
    }

    private static boolean hasEntries(@Nullable List<String> ticketIds) {
        return ticketIds != null && !ticketIds.isEmpty();
    }
}
