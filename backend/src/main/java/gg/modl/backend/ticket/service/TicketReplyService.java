package gg.modl.backend.ticket.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.request.AddNoteRequest;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.media.TicketUploads;
import gg.modl.backend.ticket.notification.TicketNotificationService;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketReplyService {
    private static final String NOT_FOUND_MESSAGE = "Ticket not found";

    private final TicketRepository ticketRepository;
    private final TicketNotificationService notificationService;
    private final TicketMessages ticketMessages;
    private final TicketReplyAppender replyAppender;
    private final TicketUploads ticketUploads;
    private final TicketChangeAuthorizer changeAuthorizer;
    private final PanelActionAuditor auditor;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public TicketReply addReply(Server server, String ticketId, AddReplyRequest request, @Nullable String staffEmail) {
        changeAuthorizer.requirePermitted(server, staffEmail, EnumSet.of(TicketChange.REPLY));
        return unitOfWork.write(() -> {
            Ticket ticket = loadTicket(ticketId);
            Instant now = clock.instant();
            TicketReply reply = replyAppender.appendStaffReply(ticket, ticketMessages.staffReply(request, now), now);
            auditor.recordStaffAction(server, staffEmail, "Replied to ticket " + ticketId);
            unitOfWork.afterCommit(() -> notificationService.notifyTicketReply(server, ticket, reply));
            return reply;
        });
    }

    public TicketReply addPublicReply(Server server, String ticketId, String content, @Nullable List<Object> attachments) {
        return unitOfWork.write(() -> {
            TicketSummary ticket = loadSummary(ticketId);
            Instant now = clock.instant();
            TicketReply reply = ticketMessages.playerReply(ticket.getCreatorName(), content, attachments, now);
            return replyAppender.appendPlayerReply(ticket.getId(), reply, TicketReplyAppender.TICKET_LOCKED, now);
        });
    }

    public TicketNote addNote(Server server, String ticketId, AddNoteRequest request, String issuerName, @Nullable String staffEmail) {
        changeAuthorizer.requirePermitted(server, staffEmail, EnumSet.of(TicketChange.NOTE));
        return unitOfWork.write(() -> {
            TicketSummary ticket = loadSummary(ticketId);
            Instant now = clock.instant();
            TicketNote note = ticketMessages.requestedNote(request, issuerName, now);
            note.setAttachments(ticketUploads.attach(note.getAttachments()));
            ticketRepository.appendNote(ticket.getId(), note, now);
            auditor.recordStaffAction(server, staffEmail, "Added a staff note to ticket " + ticketId);
            return note;
        });
    }

    public List<String> addTag(Server server, String ticketId, String tag, @Nullable String staffEmail) {
        changeAuthorizer.requirePermitted(server, staffEmail, EnumSet.of(TicketChange.TAGS));
        return unitOfWork.write(() -> {
            TicketSummary ticket = loadSummary(ticketId);
            if (ticket.getTags().contains(tag)) {
                return ticket.getTags();
            }
            ticketRepository.addTags(ticket.getId(), List.of(tag), clock.instant());
            return auditedTags(server, staffEmail, ticket, "Added tag " + tag + " to ticket " + ticket.getId());
        });
    }

    public List<String> removeTag(Server server, String ticketId, String tag, @Nullable String staffEmail) {
        changeAuthorizer.requirePermitted(server, staffEmail, EnumSet.of(TicketChange.TAGS));
        return unitOfWork.write(() -> {
            TicketSummary ticket = loadSummary(ticketId);
            if (!ticket.getTags().contains(tag)) {
                return ticket.getTags();
            }
            ticketRepository.removeTags(ticket.getId(), List.of(tag), clock.instant());
            return auditedTags(server, staffEmail, ticket, "Removed tag " + tag + " from ticket " + ticket.getId());
        });
    }

    private List<String> auditedTags(Server server, @Nullable String staffEmail, TicketSummary before, String change) {
        List<String> after = loadSummary(before.getId()).getTags();
        if (!after.equals(before.getTags())) {
            auditor.recordStaffAction(server, staffEmail, change);
        }
        return after;
    }

    private Ticket loadTicket(String ticketId) {
        return ticketRepository.findById(ticketId)
            .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND_MESSAGE));
    }

    private TicketSummary loadSummary(String ticketId) {
        return ticketRepository.findSummaries(List.of(ticketId)).stream().findFirst()
            .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND_MESSAGE));
    }
}
