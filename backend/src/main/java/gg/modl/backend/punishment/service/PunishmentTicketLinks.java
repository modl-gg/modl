package gg.modl.backend.punishment.service;

import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.ticket.service.TicketChange;
import java.util.List;

final class PunishmentTicketLinks {
    private static final List<String> LINK_ONLY = List.of(PermissionService.PUNISHMENT_MODIFY_TICKETS);
    private static final List<String> LINK_AND_CHANGE_STATUS =
        List.of(PermissionService.PUNISHMENT_MODIFY_TICKETS, TicketChange.STATUS.permission());

    private PunishmentTicketLinks() {
    }

    static List<String> permissionsToAttachAtCreation() {
        return LINK_AND_CHANGE_STATUS;
    }

    static List<String> permissionsToModify(boolean changesTicketStatus) {
        return changesTicketStatus ? LINK_AND_CHANGE_STATUS : LINK_ONLY;
    }
}
