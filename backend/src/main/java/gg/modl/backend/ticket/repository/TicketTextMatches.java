package gg.modl.backend.ticket.repository;

import java.util.ArrayList;
import java.util.List;

final class TicketTextMatches {
    private final TicketSearchStatus requested;
    private final List<String> ids = new ArrayList<>();
    private long open;
    private long closed;

    TicketTextMatches(TicketSearchStatus requested) {
        this.requested = requested;
    }

    void add(String id, TicketSearchStatus lifecycle) {
        if (lifecycle == TicketSearchStatus.OPEN) {
            open++;
        }
        if (lifecycle == TicketSearchStatus.CLOSED) {
            closed++;
        }
        if (requested.includes(lifecycle)) {
            ids.add(id);
        }
    }

    TicketCounts counts() {
        return new TicketCounts(open, closed);
    }

    int total() {
        return ids.size();
    }

    List<String> page(int page, int limit) {
        int start = Math.min((page - 1) * limit, ids.size());
        return List.copyOf(ids.subList(start, Math.min(start + limit, ids.size())));
    }
}
