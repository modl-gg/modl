package gg.modl.backend.ticket.service;

import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.ticket.dto.request.BulkTicketUpdateRequest;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import org.jspecify.annotations.Nullable;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

public enum TicketChange {
    REPLY(PermissionService.TICKET_REPLY_ALL, "reply"),
    ASSIGNMENT(PermissionService.TICKET_REPLY_ALL, "assignees"),
    DETAILS(PermissionService.TICKET_REPLY_ALL, "details"),
    STATUS(PermissionService.TICKET_CLOSE_ALL, "status"),
    VISIBILITY(PermissionService.TICKET_MANAGE_HIDE, "visibility"),
    TAGS(PermissionService.TICKET_MANAGE_TAGS, "tags"),
    NOTE(PermissionService.TICKET_REPLY_ALL_NOTES, "note");

    private final String permission;
    private final String label;

    TicketChange(String permission, String label) {
        this.permission = permission;
        this.label = label;
    }

    public String permission() {
        return permission;
    }

    public static String describe(Collection<TicketChange> changes) {
        return changes.stream().sorted().map(change -> change.label).collect(Collectors.joining(", "));
    }

    public static Set<TicketChange> requestedBy(UpdateTicketRequest request) {
        Set<TicketChange> changes = EnumSet.noneOf(TicketChange.class);
        if (request.newReply() != null) {
            changes.add(REPLY);
        }
        if (request.assignedTo() != null) {
            changes.add(ASSIGNMENT);
        }
        if (request.data() != null && !request.data().isEmpty()) {
            changes.add(DETAILS);
        }
        if (request.status() != null || request.locked() != null) {
            changes.add(STATUS);
        }
        if (request.hidden() != null) {
            changes.add(VISIBILITY);
        }
        if (request.tags() != null) {
            changes.add(TAGS);
        }
        if (request.newNote() != null) {
            changes.add(NOTE);
        }
        return changes;
    }

    public static Set<TicketChange> requestedBy(BulkTicketUpdateRequest request) {
        Set<TicketChange> changes = EnumSet.noneOf(TicketChange.class);
        if (request.locked() != null) {
            changes.add(STATUS);
        }
        if (request.assignTo() != null) {
            changes.add(ASSIGNMENT);
        }
        if (request.hidden() != null) {
            changes.add(VISIBILITY);
        }
        if (hasAny(request.addLabels()) || hasAny(request.removeLabels())) {
            changes.add(TAGS);
        }
        return changes;
    }

    private static boolean hasAny(@Nullable Collection<String> values) {
        return values != null && !values.isEmpty();
    }
}
