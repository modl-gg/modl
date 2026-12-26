package gg.modl.backend.ticket.repository;

import gg.modl.backend.retention.repository.AgeRetainedRecords;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketDraftRetention implements AgeRetainedRecords {
    private final TicketRepository tickets;

    @Override
    public long deleteOldestBatch(Instant createdBefore, int batchSize) {
        return tickets.deleteDrafts(createdBefore, batchSize);
    }
}
