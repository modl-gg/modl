package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.media.TicketUploads;
import gg.modl.backend.ticket.repository.ThreadSize;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketReplyAppender {
    public static final String TICKET_LOCKED = "Ticket is locked and cannot accept new replies";

    private final TicketRepository ticketRepository;
    private final TicketUploads ticketUploads;

    public void requireOpenForStaffReply(Ticket loaded, @Nullable TicketStatus requested) {
        if (loaded.isLocked() && (requested == null || requested.isTerminal())) {
            throw new ConflictException(TICKET_LOCKED);
        }
    }

    public TicketReply appendStaffReply(Ticket loaded, TicketReply reply, Instant now) {
        requireOpenForStaffReply(loaded, null);
        return appendStored(loaded.getId(), withAttachedUploads(reply), TICKET_LOCKED, now);
    }

    public TicketReply appendPlayerReply(String ticketId, TicketReply reply, String lockedMessage, Instant now) {
        ThreadSize thread = ticketRepository.lockThreadSize(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException("Not found"));
        if (thread.locked()) {
            throw new ConflictException(lockedMessage);
        }
        TicketReply stored = withAttachedUploads(reply);
        TicketInputLimits.requireRoomForPlayerReply(thread, ticketRepository.storedCharacters(stored));
        return appendStored(ticketId, stored, lockedMessage, now);
    }

    public TicketReply appendToDecidedTicket(String ticketId, TicketReply reply, Instant now) {
        TicketReply stored = withAttachedUploads(reply);
        ticketRepository.appendReply(ticketId, stored, now);
        return stored;
    }

    private TicketReply withAttachedUploads(TicketReply reply) {
        TicketReply stored = reply.toBuilder().attachments(ticketUploads.attach(reply.getAttachments())).build();
        TicketInputLimits.requireContent(stored);
        return stored;
    }

    private TicketReply appendStored(String ticketId, TicketReply stored, String lockedMessage, Instant now) {
        ticketRepository.appendReply(ticketId, stored, now);
        if (ticketRepository.findSummaries(List.of(ticketId)).stream().anyMatch(TicketSummary::isLocked)) {
            throw new ConflictException(lockedMessage);
        }
        return stored;
    }
}
