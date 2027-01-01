package gg.modl.backend.ticket.service;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.backend.ticket.media.TicketMediaViews;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class TicketResponseAssembler {
    private final StaffRepository staffRepository;
    private final TicketPublicLinks ticketPublicLinks;
    private final StoredMediaLinks mediaLinks;
    private final TicketMediaViews mediaViews;
    private final AutomodTicketIndex automodTickets;

    public TicketResponse toTicketResponse(Server server, Ticket ticket) {
        return toTicketResponse(ticket, staffByName(ticket), mediaViews.of(ticket.getId()),
            automodTickets.automodAmong(List.of(ticket)));
    }

    private TicketResponse toTicketResponse(Ticket ticket, Map<String, Staff> staffByName, List<TicketMediaView> media,
                                            Set<String> automod) {
        List<TicketReply> processedReplies = processRepliesWithNames(ticket, staffByName);
        String creatorName = ticket.getCreatorName() != null ? ticket.getCreatorName() : "Unknown";

        return new TicketResponse(
            ticket.getId(),
            ticket.getType().getId(),
            ticket.getType().getDisplayName(),
            ticket.getSubject() != null ? ticket.getSubject() : "No Subject",
            ticket.getStatus().getId(),
            appealWorkflowStatusId(ticket),
            creatorName,
            ticket.getCreatorUuid(),
            creatorName,
            ticket.getReportedPlayer(),
            ticket.getReportedPlayerUuid(),
            ticket.getCreated(),
            ticket.isLocked(),
            processedReplies,
            currentNotes(ticket.getNotes()),
            ticket.getTags(),
            mediaLinks.inMap(ticket.getFormData()),
            ticket.getData(),
            ticket.getChatMessages(),
            ticket.getAiAnalysis(),
            ticket.isEmailAuthEnabled(),
            ticket.isHidden(),
            ticketPublicLinks.replay(media),
            ticket.getAssignedTo(),
            media,
            automod.contains(ticket.getId()),
            automod.contains(ticket.getId()) || ticket.filedWithoutPlayer()
        );
    }

    @Nullable
    private static String appealWorkflowStatusId(Ticket ticket) {
        if (ticket.getAppealWorkflowStatus() != null) {
            return ticket.getAppealWorkflowStatus().getId();
        }
        return ticket.getType() == TicketCategory.APPEAL ? AppealWorkflowStatus.OPEN.getId() : null;
    }

    private Map<String, Staff> staffByName(Ticket ticket) {
        if (ticket.getReplies() == null) {
            return Map.of();
        }
        Set<String> names = ticket.getReplies().stream()
            .filter(TicketResponseAssembler::needsStaffHead)
            .map(TicketReply::getName)
            .filter(StringUtils::hasText)
            .collect(Collectors.toSet());
        return names.isEmpty() ? Map.of() : staffRepository.findByUsernames(names).stream()
            .collect(Collectors.toMap(Staff::getUsername, Function.identity(), (first, second) -> first));
    }

    private static boolean needsStaffHead(TicketReply reply) {
        return reply.isStaff() && !StringUtils.hasText(reply.getAvatar());
    }

    private static @Nullable String staffHead(TicketReply reply, @Nullable Staff staff) {
        if (staff == null || (reply.getAuthorId() != null && !reply.getAuthorId().equals(staff.getId()))) {
            return reply.getAvatar();
        }
        return headOf(staff.getAssignedMinecraftUuid());
    }

    private static @Nullable String headOf(@Nullable String minecraftUuid) {
        return StringUtils.hasText(minecraftUuid) ? "https://mc-heads.net/avatar/" + minecraftUuid + "/32" : null;
    }

    private List<TicketNote> currentNotes(@Nullable List<TicketNote> notes) {
        if (notes == null) {
            return List.of();
        }
        return notes.stream()
            .map(note -> note.toBuilder()
                .text(mediaLinks.inText(note.getText()))
                .attachments(mediaLinks.inList(note.getAttachments()))
                .build())
            .toList();
    }

    private List<TicketReply> processRepliesWithNames(Ticket ticket, Map<String, Staff> staffByName) {
        if (ticket.getReplies() == null || ticket.getReplies().isEmpty()) {
            return ticket.getReplies();
        }

        String creatorName = ticket.getCreatorName() != null ? ticket.getCreatorName() : "Player";
        String creatorHead = headOf(ticket.getCreatorUuid());
        return ticket.getReplies()
            .stream().map(reply -> {
                String name = reply.getName();
                if (name == null || name.isBlank()) {
                    name = reply.isStaff() ? "Staff" : creatorName;
                }
                String type = reply.getType();
                if (type == null || type.isBlank()) {
                    type = reply.isStaff() ? "staff" : "user";
                }
                String avatar = needsStaffHead(reply) ? staffHead(reply, staffByName.get(name)) : reply.getAvatar();
                if (!reply.isStaff() && !TicketMessages.SYSTEM_TYPE.equals(type)) {
                    avatar = creatorHead;
                }
                return reply.toBuilder()
                    .name(name)
                    .type(type)
                    .avatar(avatar)
                    .content(mediaLinks.inTextIfPresent(reply.getContent()))
                    .attachments(mediaLinks.inList(reply.getAttachments()))
                    .build();
            }).toList();
    }
}
