package gg.modl.backend.ticket.dto.request;

import org.jspecify.annotations.Nullable;
import java.util.List;

public record BulkTicketUpdateRequest(
    List<String> ticketIds,
    @Nullable Boolean locked,
    @Nullable List<String> addLabels,
    @Nullable List<String> removeLabels,
    @Nullable List<String> assignees,
    @Nullable Boolean hidden
) {
}
