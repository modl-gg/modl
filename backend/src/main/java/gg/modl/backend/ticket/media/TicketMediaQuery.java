package gg.modl.backend.ticket.media;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketMediaQuery {
    public static final int MAX_TICKETS = 50;

    private final TicketMediaViews views;
    private final UnitOfWork unitOfWork;

    public Map<String, List<TicketMediaView>> of(List<String> ticketIds) {
        List<String> distinct = ticketIds.stream().filter(id -> !id.isBlank()).distinct().toList();
        if (distinct.size() > MAX_TICKETS) {
            throw new ValidationException("At most " + MAX_TICKETS + " tickets can be listed at once", "INVALID_ARGUMENT");
        }
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return unitOfWork.read(() -> views.ofTickets(distinct));
    }
}
