package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketNote;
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
    public static final String NOT_SUBMITTED = "TICKET_NOT_SUBMITTED";
    public static final String TICKET_LOCKED = "Ticket is locked and cannot accept new replies";

    private final TicketRepository ticketRepository;
    private final TicketUploads ticketUploads;

    public void requireOpenForStaffReply(Ticket loaded, @Nullable TicketStatus requested) {
        if (loaded.isLocked() && (requested == null || requested.isTerminal())) {
            throw new ConflictException(TICKET_LOCKED);
        }
    }

    public TicketReply appendPlayerReply(String ticketId, TicketReply reply, String lockedMessage, Instant now) {
        ThreadSize thread = lockedThread(ticketId);
        if (thread.locked()) {
            throw new ConflictException(lockedMessage);
        }
        if (thread.status() == TicketStatus.UNFINISHED) {
            throw new ConflictException("This ticket has to be submitted before it can get replies", NOT_SUBMITTED);
        }
        TicketReply stored = withAttachedUploads(reply);
        TicketInputLimits.requireRoomForPlayerReply(thread, ticketRepository.storedCharacters(stored));
        ticketRepository.appendReply(ticketId, stored, now);
        if (ticketRepository.findSummaries(List.of(ticketId)).stream().anyMatch(TicketSummary::isLocked)) {
            throw new ConflictException(lockedMessage);
        }
        return stored;
    }

    public void requireRoomForStaff(String ticketId, @Nullable TicketReply reply, @Nullable TicketNote note) {
        int added = (reply != null ? ticketRepository.storedCharacters(reply) : 0)
            + (note != null ? ticketRepository.storedCharacters(note) : 0);
        if (added > 0) {
            TicketInputLimits.requireRoomForStaffText(lockedThread(ticketId), added);
        }
    }

    private ThreadSize lockedThread(String ticketId) {
        return ticketRepository.lockThreadSize(ticketId).orElseThrow(() -> new ResourceNotFoundException("Not found"));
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
}
